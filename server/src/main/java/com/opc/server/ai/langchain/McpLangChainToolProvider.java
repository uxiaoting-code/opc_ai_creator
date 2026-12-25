package com.opc.server.ai.langchain;

import com.opc.server.dto.McpInvokeResponse;
import com.opc.server.entity.AiToolCallLog;
import com.opc.server.entity.McpTool;
import com.opc.server.repository.AiToolCallLogRepository;
import com.opc.server.service.McpService;
import dev.langchain4j.agent.tool.ToolExecutionRequest;
import dev.langchain4j.agent.tool.ToolSpecification;
import dev.langchain4j.model.chat.request.json.JsonArraySchema;
import dev.langchain4j.model.chat.request.json.JsonBooleanSchema;
import dev.langchain4j.model.chat.request.json.JsonEnumSchema;
import dev.langchain4j.model.chat.request.json.JsonIntegerSchema;
import dev.langchain4j.model.chat.request.json.JsonNumberSchema;
import dev.langchain4j.model.chat.request.json.JsonObjectSchema;
import dev.langchain4j.model.chat.request.json.JsonRawSchema;
import dev.langchain4j.model.chat.request.json.JsonSchemaElement;
import dev.langchain4j.model.chat.request.json.JsonStringSchema;
import dev.langchain4j.service.tool.ToolExecutionRequestUtil;
import dev.langchain4j.service.tool.ToolExecutor;
import dev.langchain4j.service.tool.ToolProvider;
import dev.langchain4j.service.tool.ToolProviderRequest;
import dev.langchain4j.service.tool.ToolProviderResult;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 把管理端启用的 MCP 工具动态映射成 LangChain4j 工具。
 *
 * <p>模型的工具名使用冻结的 {@code toolKey}；执行时再按数据库 id 找回真实远端工具名。
 * 每次调用都写 {@code t_ai_tool_call}，与项目内置业务工具共用同一套审计口径。
 */
public final class McpLangChainToolProvider implements ToolProvider {

    private static final Logger log = LoggerFactory.getLogger(McpLangChainToolProvider.class);

    private final Long userId;
    private final Long sessionId;
    private final McpService mcpService;
    private final AiToolCallLogRepository logRepository;
    private final ObjectMapper objectMapper;
    private final Set<String> allowedToolKeys;

    public McpLangChainToolProvider(Long userId,
                                    Long sessionId,
                                    McpService mcpService,
                                    AiToolCallLogRepository logRepository,
                                    ObjectMapper objectMapper) {
        this(userId, sessionId, mcpService, logRepository, objectMapper, null);
    }

    public McpLangChainToolProvider(Long userId,
                                    Long sessionId,
                                    McpService mcpService,
                                    AiToolCallLogRepository logRepository,
                                    ObjectMapper objectMapper,
                                    Set<String> allowedToolKeys) {
        this.userId = userId;
        this.sessionId = sessionId;
        this.mcpService = mcpService;
        this.logRepository = logRepository;
        this.objectMapper = objectMapper;
        this.allowedToolKeys = allowedToolKeys;
    }

    @Override
    public ToolProviderResult provideTools(ToolProviderRequest request) {
        Map<ToolSpecification, ToolExecutor> tools = new LinkedHashMap<>();
        for (McpTool tool : mcpService.listRunnableTools()) {
            if (allowedToolKeys != null && !allowedToolKeys.contains(tool.getToolKey())) {
                continue;
            }
            ToolSpecification specification = ToolSpecification.builder()
                    .name(modelToolName(tool.getToolKey()))
                    .description(defaultIfBlank(
                            tool.getDescription(),
                            tool.getDisplayName() == null
                                    ? "MCP 工具：" + tool.getToolName()
                                    : tool.getDisplayName()))
                    .parameters(schema(tool.getInputSchema()))
                    .build();
            tools.put(specification, executor(tool));
        }
        return new ToolProviderResult(tools);
    }

    @Override
    public boolean isDynamic() {
        return true;
    }

    private ToolExecutor executor(McpTool tool) {
        return (request, memoryId) -> execute(tool, request);
    }

    private String execute(McpTool tool, ToolExecutionRequest request) {
        long start = System.currentTimeMillis();
        Map<String, Object> arguments = Map.of();
        try {
            String raw = request == null ? null : request.arguments();
            if (raw != null && !raw.isBlank()) {
                arguments = ToolExecutionRequestUtil.argumentsAsMap(raw);
            }
            McpInvokeResponse response = mcpService.invokeForAi(tool.getId(), arguments);
            long elapsed = System.currentTimeMillis() - start;
            record(tool.getToolKey(), arguments,
                    response.success() ? response.result() : errorJson(response.errorMessage()),
                    response.success(), elapsed,
                    response.success() ? null : response.errorMessage());
            return response.success()
                    ? defaultIfBlank(response.result(), "{}")
                    : errorJson(response.errorMessage());
        } catch (Exception error) {
            String message = safeMessage(error);
            record(tool.getToolKey(), arguments, errorJson(message), false,
                    System.currentTimeMillis() - start, message);
            return errorJson(message);
        }
    }

    private void record(String toolName, Map<String, Object> input, String output,
                        boolean success, long elapsedMs, String errorMessage) {
        try {
            logRepository.save(AiToolCallLog.builder()
                    .sessionId(sessionId)
                    .userId(userId)
                    .toolName(toolName)
                    .inputJson(truncate(toJson(input), 4000))
                    .outputJson(truncate(output, 4000))
                    .success(success)
                    .elapsedMs(elapsedMs)
                    .errorMsg(truncate(errorMessage, 1000))
                    .build());
        } catch (Exception e) {
            log.warn("记录 MCP 工具调用失败 tool={} message={}", toolName, e.getMessage());
        }
    }

    private JsonObjectSchema schema(String rawSchema) {
        if (rawSchema == null || rawSchema.isBlank()) {
            return JsonObjectSchema.builder().build();
        }
        try {
            JsonNode root = objectMapper.readTree(rawSchema);
            if (root == null || !root.isObject()) {
                return JsonObjectSchema.builder().build();
            }
            JsonObjectSchema.Builder builder = JsonObjectSchema.builder();
            String description = text(root, "description");
            if (description != null && !description.isBlank()) {
                builder.description(description);
            }
            JsonNode properties = root.get("properties");
            if (properties != null && properties.isObject()) {
                for (Map.Entry<String, JsonNode> entry : properties.properties()) {
                    builder.addProperty(entry.getKey(), element(entry.getValue()));
                }
            }
            JsonNode required = root.get("required");
            if (required != null && required.isArray()) {
                List<String> names = new ArrayList<>();
                for (JsonNode value : required) {
                    if (value.isString() && !value.asText().isBlank()) {
                        names.add(value.asText());
                    }
                }
                if (!names.isEmpty()) {
                    builder.required(names);
                }
            }
            JsonNode additional = root.get("additionalProperties");
            if (additional != null && additional.isBoolean()) {
                builder.additionalProperties(additional.asBoolean());
            }
            return builder.build();
        } catch (Exception e) {
            log.warn("MCP 工具 inputSchema 解析失败，使用空对象参数：{}", e.getMessage());
            return JsonObjectSchema.builder().build();
        }
    }

    private JsonSchemaElement element(JsonNode schema) {
        if (schema == null || !schema.isObject()) {
            return JsonRawSchema.from("{}");
        }
        String description = text(schema, "description");
        String type = schemaType(schema);
        if ("object".equals(type)) {
            JsonObjectSchema.Builder builder = JsonObjectSchema.builder();
            if (description != null && !description.isBlank()) {
                builder.description(description);
            }
            JsonNode properties = schema.get("properties");
            if (properties != null && properties.isObject()) {
                for (Map.Entry<String, JsonNode> entry : properties.properties()) {
                    builder.addProperty(entry.getKey(), element(entry.getValue()));
                }
            }
            JsonNode required = schema.get("required");
            if (required != null && required.isArray()) {
                List<String> names = new ArrayList<>();
                for (JsonNode value : required) {
                    if (value.isString()) {
                        names.add(value.asText());
                    }
                }
                if (!names.isEmpty()) {
                    builder.required(names);
                }
            }
            return builder.build();
        }
        if ("array".equals(type)) {
            JsonArraySchema.Builder builder = JsonArraySchema.builder();
            if (description != null && !description.isBlank()) {
                builder.description(description);
            }
            builder.items(element(schema.get("items")));
            return builder.build();
        }
        if ("integer".equals(type)) {
            JsonIntegerSchema.Builder builder = JsonIntegerSchema.builder();
            if (description != null && !description.isBlank()) {
                builder.description(description);
            }
            return builder.build();
        }
        if ("number".equals(type)) {
            JsonNumberSchema.Builder builder = JsonNumberSchema.builder();
            if (description != null && !description.isBlank()) {
                builder.description(description);
            }
            return builder.build();
        }
        if ("boolean".equals(type)) {
            JsonBooleanSchema.Builder builder = JsonBooleanSchema.builder();
            if (description != null && !description.isBlank()) {
                builder.description(description);
            }
            return builder.build();
        }
        if ("string".equals(type) || type == null) {
            JsonNode enumValues = schema.get("enum");
            if (enumValues != null && enumValues.isArray()) {
                List<String> values = new ArrayList<>();
                for (JsonNode value : enumValues) {
                    values.add(value.asText());
                }
                if (!values.isEmpty()) {
                    JsonEnumSchema.Builder builder = JsonEnumSchema.builder().enumValues(values);
                    if (description != null && !description.isBlank()) {
                        builder.description(description);
                    }
                    return builder.build();
                }
            }
            JsonStringSchema.Builder builder = JsonStringSchema.builder();
            if (description != null && !description.isBlank()) {
                builder.description(description);
            }
            return builder.build();
        }
        return JsonRawSchema.from(schema.toString());
    }

    private static String schemaType(JsonNode schema) {
        JsonNode type = schema.get("type");
        if (type == null || type.isNull()) {
            return null;
        }
        if (type.isString()) {
            return type.asText();
        }
        if (type.isArray()) {
            for (JsonNode value : type) {
                if (value.isString() && !"null".equals(value.asText())) {
                    return value.asText();
                }
            }
        }
        return null;
    }

    private String errorJson(String message) {
        try {
            return objectMapper.writeValueAsString(
                    Map.of("error", defaultIfBlank(message, "MCP 工具调用失败")));
        } catch (Exception e) {
            return "{\"error\":\"MCP 工具调用失败\"}";
        }
    }

    private static String modelToolName(String toolKey) {
        String safe = toolKey.replaceAll("[^A-Za-z0-9_-]", "_");
        if (safe.length() <= 64) {
            return safe;
        }
        String hash = Integer.toUnsignedString(safe.hashCode(), 16);
        return safe.substring(0, 54) + "_" + hash;
    }

    private String toJson(Object value) {
        try {
            return objectMapper.writeValueAsString(value);
        } catch (Exception e) {
            return String.valueOf(value);
        }
    }

    private static String text(JsonNode node, String field) {
        JsonNode value = node == null ? null : node.get(field);
        return value == null || value.isNull() ? null : value.asText();
    }

    private static String defaultIfBlank(String value, String fallback) {
        return value == null || value.isBlank() ? fallback : value;
    }

    private static String safeMessage(Throwable error) {
        if (error == null) {
            return "MCP 工具调用失败";
        }
        return error.getMessage() == null || error.getMessage().isBlank()
                ? error.getClass().getSimpleName() : error.getMessage();
    }

    private static String truncate(String value, int max) {
        if (value == null) {
            return null;
        }
        return value.length() <= max ? value : value.substring(0, max);
    }
}
