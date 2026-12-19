package com.opc.server.mcp;

import com.opc.server.dto.McpInvokeResponse;
import com.opc.server.service.McpService;
import org.springframework.stereotype.Component;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** 执行智能体编排节点里引用的真实 MCP 工具。 */
@Component
public class McpNodeExecutor {

    private final McpService mcpService;
    private final ObjectMapper objectMapper;

    public McpNodeExecutor(McpService mcpService, ObjectMapper objectMapper) {
        this.mcpService = mcpService;
        this.objectMapper = objectMapper;
    }

    public Execution execute(Long toolId, String toolKey, String paramsJson, String input) {
        long start = System.currentTimeMillis();
        try {
            Long resolvedId = toolId;
            if (resolvedId == null && toolKey != null && !toolKey.isBlank()) {
                resolvedId = mcpService.findToolByKey(toolKey)
                        .orElseThrow(() -> new McpProtocolException("MCP 工具不存在：" + toolKey))
                        .getId();
            }
            if (resolvedId == null) {
                throw new McpProtocolException("MCP 节点缺少 toolRefId 或 toolKey");
            }
            Map<String, Object> arguments = arguments(paramsJson, input);
            McpInvokeResponse response = mcpService.invokeForAi(resolvedId, arguments);
            return new Execution(
                    response.success(),
                    response.result(),
                    response.errorMessage(),
                    response.elapsedMs()
            );
        } catch (Exception error) {
            return new Execution(
                    false,
                    null,
                    safeMessage(error),
                    System.currentTimeMillis() - start
            );
        }
    }

    private Map<String, Object> arguments(String paramsJson, String input) {
        if (paramsJson == null || paramsJson.isBlank()) {
            Map<String, Object> args = new LinkedHashMap<>();
            args.put("input", input == null ? "" : input);
            return args;
        }
        try {
            JsonNode node = objectMapper.readTree(paramsJson);
            if (!node.isObject()) {
                throw new McpProtocolException("MCP 节点 paramsJson 必须是 JSON 对象");
            }
            JsonNode replaced = replaceInput(node, input == null ? "" : input);
            return objectMapper.readValue(
                    replaced.toString(),
                    new TypeReference<Map<String, Object>>() {
                    });
        } catch (McpProtocolException e) {
            throw e;
        } catch (Exception e) {
            throw new McpProtocolException("MCP 节点 paramsJson 不是合法 JSON 对象", e);
        }
    }

    private JsonNode replaceInput(JsonNode node, String input) {
        if (node == null) {
            return null;
        }
        if (node.isString()) {
            return objectMapper.valueToTree(
                    node.asText().replace("{{input}}", input));
        }
        if (node.isArray()) {
            List<Object> values = new ArrayList<>();
            for (JsonNode item : node) {
                JsonNode replaced = replaceInput(item, input);
                values.add(replaced == null ? null : objectMapper.convertValue(
                        replaced, Object.class));
            }
            return objectMapper.valueToTree(values);
        }
        if (node.isObject()) {
            Map<String, Object> values = new LinkedHashMap<>();
            for (Map.Entry<String, JsonNode> entry : node.properties()) {
                JsonNode replaced = replaceInput(entry.getValue(), input);
                values.put(entry.getKey(), replaced == null
                        ? null : objectMapper.convertValue(replaced, Object.class));
            }
            return objectMapper.valueToTree(values);
        }
        return node;
    }

    private static String safeMessage(Throwable error) {
        if (error == null) {
            return "MCP 工具调用失败";
        }
        return error.getMessage() == null || error.getMessage().isBlank()
                ? error.getClass().getSimpleName() : error.getMessage();
    }

    public record Execution(
            boolean success,
            String output,
            String errorMessage,
            long elapsedMs
    ) {
    }
}
