package com.opc.server.mcp;

import com.opc.server.dto.McpInvokeResponse;
import com.opc.server.service.McpService;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.ObjectMapper;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class McpNodeExecutorTest {

    @Test
    void substitutesInputPlaceholderAndCallsRealTool() {
        McpService service = mock(McpService.class);
        when(service.invokeForAi(eq(12L), eq(Map.of(
                "query", "家居趋势", "limit", 3))))
                .thenReturn(new McpInvokeResponse(true, 25, "{\"ok\":true}", null));
        McpNodeExecutor executor = new McpNodeExecutor(service, new ObjectMapper());

        McpNodeExecutor.Execution execution = executor.execute(
                12L, "mcp_1_search",
                "{\"query\":\"{{input}}\",\"limit\":3}",
                "家居趋势");

        assertThat(execution.success()).isTrue();
        assertThat(execution.output()).isEqualTo("{\"ok\":true}");
        verify(service).invokeForAi(12L, Map.of("query", "家居趋势", "limit", 3));
    }

    @Test
    void emptyParamsSendsInputArgument() {
        McpService service = mock(McpService.class);
        when(service.invokeForAi(eq(12L), eq(Map.of("input", "hello"))))
                .thenReturn(new McpInvokeResponse(true, 1, "ok", null));
        McpNodeExecutor executor = new McpNodeExecutor(service, new ObjectMapper());

        McpNodeExecutor.Execution execution = executor.execute(
                12L, null, null, "hello");

        assertThat(execution.success()).isTrue();
    }
}
