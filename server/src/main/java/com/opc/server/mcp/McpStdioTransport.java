package com.opc.server.mcp;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * MCP STDIO Client。
 *
 * <p>使用 MCP 标准的逐行 JSON-RPC（一行一条消息），不经过 shell。`command` 推荐保存成
 * JSON 字符串数组；也兼容普通带引号的命令行字符串。
 */
public final class McpStdioTransport implements McpMessageTransport {

    private final ObjectMapper objectMapper;
    private final Process process;
    private final BufferedWriter writer;
    private final Object writeLock = new Object();
    private final ConcurrentHashMap<String, CompletableFuture<JsonNode>> pending =
            new ConcurrentHashMap<>();
    private final AtomicBoolean closed = new AtomicBoolean();

    public McpStdioTransport(String command,
                             String envJson,
                             ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
        List<String> commandLine = parseCommand(command, objectMapper, true);
        if (commandLine.isEmpty()) {
            throw new McpProtocolException("STDIO command 不能为空");
        }
        ProcessBuilder builder = new ProcessBuilder(commandLine);
        applyEnvironment(builder, envJson, objectMapper);
        try {
            this.process = builder.redirectErrorStream(false).start();
            this.writer = new BufferedWriter(new OutputStreamWriter(
                    process.getOutputStream(), StandardCharsets.UTF_8));
        } catch (Exception e) {
            throw new McpProtocolException("无法启动 MCP STDIO 进程：" + safeMessage(e), e);
        }
        Thread.ofPlatform().daemon(true).name("opc-mcp-stdio-stdout")
                .start(() -> readStdout(process));
        Thread.ofPlatform().daemon(true).name("opc-mcp-stdio-stderr")
                .start(() -> drainStderr(process));
    }

    @Override
    public JsonNode request(JsonNode message, Duration timeout) {
        String id = idOf(message);
        if (id == null) {
            throw new McpProtocolException("MCP STDIO 请求缺少 id");
        }
        CompletableFuture<JsonNode> future = new CompletableFuture<>();
        pending.put(id, future);
        try {
            writeLine(message);
            return future.get(timeout.toMillis(), TimeUnit.MILLISECONDS);
        } catch (TimeoutException e) {
            throw new McpProtocolException("等待 MCP STDIO 响应超时", e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new McpProtocolException("等待 MCP STDIO 响应被中断", e);
        } catch (McpProtocolException e) {
            throw e;
        } catch (Exception e) {
            throw new McpProtocolException("MCP STDIO 请求失败：" + safeMessage(e), e);
        } finally {
            pending.remove(id);
        }
    }

    @Override
    public void notify(JsonNode message, Duration timeout) {
        writeLine(message);
    }

    @Override
    public void close() {
        if (!closed.compareAndSet(false, true)) {
            return;
        }
        try {
            writer.close();
        } catch (Exception ignored) {
            // 继续关闭子进程。
        }
        process.destroy();
        try {
            if (!process.waitFor(2, TimeUnit.SECONDS)) {
                process.destroyForcibly();
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            process.destroyForcibly();
        }
        McpProtocolException failure = new McpProtocolException("MCP STDIO 进程已关闭");
        pending.values().forEach(future -> future.completeExceptionally(failure));
        pending.clear();
    }

    private void writeLine(JsonNode message) {
        try {
            String json = objectMapper.writeValueAsString(message)
                    .replace("\r", "").replace("\n", " ");
            synchronized (writeLock) {
                writer.write(json);
                writer.newLine();
                writer.flush();
            }
        } catch (Exception e) {
            throw new McpProtocolException("写入 MCP STDIO 失败：" + safeMessage(e), e);
        }
    }

    private void readStdout(Process running) {
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(
                running.getInputStream(), StandardCharsets.UTF_8))) {
            String line;
            while (!closed.get() && (line = reader.readLine()) != null) {
                if (line.isBlank()) {
                    continue;
                }
                if (line.length() > 2_000_000) {
                    throw new McpProtocolException("MCP STDIO 单条消息超过大小限制");
                }
                JsonNode node = objectMapper.readTree(line);
                JsonNode idNode = node == null || !node.isObject() ? null : node.get("id");
                String id = idNode == null || idNode.isNull() ? null : idNode.asText();
                if (id != null) {
                    CompletableFuture<JsonNode> future = pending.remove(id);
                    if (future != null) {
                        future.complete(node);
                    }
                }
            }
            failAll(new McpProtocolException("MCP STDIO 进程提前退出"));
        } catch (Exception e) {
            if (!closed.get()) {
                failAll(new McpProtocolException(
                        "读取 MCP STDIO 输出失败：" + safeMessage(e), e));
            }
        }
    }

    private void drainStderr(Process running) {
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(
                running.getErrorStream(), StandardCharsets.UTF_8))) {
            while (!closed.get() && reader.readLine() != null) {
                // 持续排空 stderr，避免子进程写满管道后阻塞。
            }
        } catch (Exception ignored) {
            // 子进程结束属于正常生命周期。
        }
    }

    private void failAll(McpProtocolException failure) {
        pending.values().forEach(future -> future.completeExceptionally(failure));
        pending.clear();
    }

    private static String idOf(JsonNode message) {
        JsonNode id = message == null ? null : message.get("id");
        return id == null || id.isNull() ? null : id.asText();
    }

    static List<String> parseCommand(String command, ObjectMapper objectMapper,
                                     boolean jsonArrayAllowed) {
        if (command == null || command.isBlank()) {
            return List.of();
        }
        String value = command.trim();
        if (jsonArrayAllowed && value.startsWith("[")) {
            try {
                JsonNode node = objectMapper.readTree(value);
                if (!node.isArray()) {
                    throw new McpProtocolException("STDIO command JSON 必须是字符串数组");
                }
                List<String> result = new ArrayList<>();
                for (JsonNode item : node) {
                    if (!item.isString() || item.asText().isBlank()) {
                        throw new McpProtocolException("STDIO command 数组只能包含非空字符串");
                    }
                    result.add(item.asText());
                }
                return result;
            } catch (McpProtocolException e) {
                throw e;
            } catch (Exception e) {
                throw new McpProtocolException("STDIO command JSON 解析失败", e);
            }
        }
        return tokenize(value);
    }

    private static List<String> tokenize(String command) {
        List<String> result = new ArrayList<>();
        StringBuilder current = new StringBuilder();
        char quote = 0;
        boolean escaped = false;
        for (int i = 0; i < command.length(); i++) {
            char c = command.charAt(i);
            if (escaped) {
                current.append(c);
                escaped = false;
            } else if (c == '\\' && quote != '\'') {
                escaped = true;
            } else if (quote != 0) {
                if (c == quote) {
                    quote = 0;
                } else {
                    current.append(c);
                }
            } else if (c == '"' || c == '\'') {
                quote = c;
            } else if (Character.isWhitespace(c)) {
                if (!current.isEmpty()) {
                    result.add(current.toString());
                    current.setLength(0);
                }
            } else {
                current.append(c);
            }
        }
        if (escaped) {
            current.append('\\');
        }
        if (quote != 0) {
            throw new McpProtocolException("STDIO command 引号未闭合");
        }
        if (!current.isEmpty()) {
            result.add(current.toString());
        }
        return result;
    }

    private static void applyEnvironment(ProcessBuilder builder, String envJson,
                                         ObjectMapper objectMapper) {
        if (envJson == null || envJson.isBlank()) {
            return;
        }
        try {
            JsonNode node = objectMapper.readTree(envJson);
            if (!node.isObject()) {
                throw new McpProtocolException("envJson 必须是 JSON 对象");
            }
            Map<String, String> env = builder.environment();
            for (Map.Entry<String, JsonNode> entry : node.properties()) {
                if (entry.getValue().isNull()) {
                    env.remove(entry.getKey());
                } else {
                    env.put(entry.getKey(), entry.getValue().asText());
                }
            }
        } catch (McpProtocolException e) {
            throw e;
        } catch (Exception e) {
            throw new McpProtocolException("envJson 解析失败", e);
        }
    }

    private static String safeMessage(Exception e) {
        return e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage();
    }
}
