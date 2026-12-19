package com.opc.server.ai.langchain;

import com.opc.server.dto.McpInvokeResponse;
import com.opc.server.entity.McpTool;
import com.opc.server.repository.AiToolCallLogRepository;
import com.opc.server.service.McpService;
import dev.langchain4j.agent.tool.ToolExecutionRequest;
import dev.langchain4j.agent.tool.ToolSpecification;
import dev.langchain4j.service.tool.ToolExecutor;
import dev.langchain4j.service.tool.ToolProviderResult;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.ObjectMapper;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class McpLangChainToolProviderTest {

    @Test
    void exposesEnabledMcpToolAndRoutesCallThroughInvokeService() {
        McpService mcpService = mock(McpService.class);
        AiToolCallLogRepository logRepository = mock(AiToolCallLogRepository.class);
        ObjectMapper mapper = new ObjectMapper();
        McpTool tool = McpTool.builder()
                .serverId(2L)
                .toolName("market_brief")
                .toolKey("mcp_2_market_brief")
                .displayName("市场简报")
                .description("查询目标市场趋势")
                .inputSchema("""
                        {"type":"object","properties":{"query":{"type":"string","description":"检索词"}},
                         "required":["query"]}
                        """)
                .enabled(true)
                .deleted(false)
                .build();
        tool.setId(9L);
        when(mcpService.listRunnableTools()).thenReturn(List.of(tool));
        when(mcpService.invokeForAi(eq(9L), anyMap()))
                .thenReturn(new McpInvokeResponse(true, 42, "{\"trend\":\"浅色系\"}", null));

        McpLangChainToolProvider provider = new McpLangChainToolProvider(
                1L, 10L, mcpService, logRepository, mapper);
        ToolProviderResult provided = provider.provideTools(null);

        assertThat(provided.tools()).hasSize(1);
        ToolSpecification specification = provided.tools().keySet().iterator().next();
        assertThat(specification.name()).isEqualTo("mcp_2_market_brief");
        assertThat(specification.description()).isEqualTo("查询目标市场趋势");
        assertThat(specification.parameters().properties()).containsKey("query");
        assertThat(specification.parameters().required()).containsExactly("query");

        ToolExecutor executor = provided.tools().get(specification);
        String output = executor.execute(ToolExecutionRequest.builder()
                .id("call-1")
                .name(specification.name())
                .arguments("{\"query\":\"东南亚家居\"}")
                .build(), "memory");

        assertThat(output).isEqualTo("{\"trend\":\"浅色系\"}");
        verify(mcpService).invokeForAi(9L, Map.of("query", "东南亚家居"));
        verify(logRepository).save(org.mockito.ArgumentMatchers.any());
    }
}
