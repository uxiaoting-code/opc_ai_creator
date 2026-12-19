package com.opc.server.mcp;

import org.junit.jupiter.api.Test;
import tools.jackson.databind.ObjectMapper;

import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class McpStdioTransportTest {

    @Test
    void discoversAndCallsToolOverStandardInputOutput() throws Exception {
        ObjectMapper mapper = new ObjectMapper();
        String java = Path.of(System.getProperty("java.home"), "bin", "java").toString();
        String classpath = System.getProperty(
                "surefire.test.class.path", System.getProperty("java.class.path"));
        String command = mapper.writeValueAsString(List.of(
                java, "-cp", classpath, McpStdioTestServer.class.getName()));

        McpStdioTransport transport = new McpStdioTransport(command, null, mapper);
        McpProtocolClient client = McpProtocolClient.connect(
                transport, mapper, Duration.ofSeconds(5), Duration.ofSeconds(5));
        try {
            assertThat(client.listTools())
                    .extracting(McpRemoteTool::name)
                    .containsExactly("echo");
            McpCallResult result = client.callTool("echo", Map.of("input", "你好 MCP"));
            assertThat(result.success()).isTrue();
            assertThat(result.content()).isEqualTo("你好 MCP");
        } finally {
            client.close();
        }
    }
}
