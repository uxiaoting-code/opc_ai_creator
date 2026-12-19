package com.opc.server.mcp;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.io.PrintWriter;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** STDIO 传输测试用的最小标准 MCP Server。 */
public final class McpStdioTestServer {

    private McpStdioTestServer() {
    }

    public static void main(String[] args) throws Exception {
        ObjectMapper mapper = new ObjectMapper();
        try (BufferedReader reader = new BufferedReader(
                new InputStreamReader(System.in, StandardCharsets.UTF_8));
             PrintWriter writer = new PrintWriter(new OutputStreamWriter(
                     System.out, StandardCharsets.UTF_8), true)) {
            String line;
            while ((line = reader.readLine()) != null) {
                JsonNode message = mapper.readTree(line);
                JsonNode id = message.get("id");
                if (id == null) {
                    continue;
                }
                String method = message.path("method").asText();
                Map<String, Object> result = new LinkedHashMap<>();
                if ("initialize".equals(method)) {
                    result.put("protocolVersion", "2025-06-18");
                    result.put("capabilities", Map.of("tools", Map.of()));
                    result.put("serverInfo", Map.of("name", "stdio-test", "version", "1"));
                } else if ("tools/list".equals(method)) {
                    result.put("tools", List.of(Map.of(
                            "name", "echo",
                            "description", "回显 input",
                            "inputSchema", Map.of(
                                    "type", "object",
                                    "properties", Map.of(
                                            "input", Map.of("type", "string")
                                    ),
                                    "required", List.of("input")
                            )
                    )));
                } else if ("tools/call".equals(method)) {
                    String input = message.path("params").path("arguments")
                            .path("input").asText();
                    result.put("content", List.of(Map.of("type", "text", "text", input)));
                    result.put("isError", false);
                } else {
                    result.put("ok", true);
                }
                Map<String, Object> response = new LinkedHashMap<>();
                response.put("jsonrpc", "2.0");
                response.put("id", id);
                response.put("result", result);
                writer.println(mapper.writeValueAsString(response));
            }
        }
    }
}
