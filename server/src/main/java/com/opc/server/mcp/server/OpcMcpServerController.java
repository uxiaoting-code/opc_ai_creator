package com.opc.server.mcp.server;

import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import tools.jackson.databind.JsonNode;

/** 对外只读 MCP Server，Streamable HTTP，无状态 JSON 响应。 */
@RestController
@RequestMapping("/mcp")
public class OpcMcpServerController {

    private final OpcMcpProtocolService protocolService;

    public OpcMcpServerController(OpcMcpProtocolService protocolService) {
        this.protocolService = protocolService;
    }

    @PostMapping(consumes = MediaType.APPLICATION_JSON_VALUE,
            produces = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<Object> rpc(
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false)
            String authorization,
            @RequestHeader(value = "MCP-Protocol-Version", required = false)
            String protocolVersion,
            @RequestBody(required = false) JsonNode body) {
        OpcMcpProtocolService.Response response =
                protocolService.handle(authorization, protocolVersion, body);
        ResponseEntity.BodyBuilder builder = ResponseEntity.status(response.status());
        if (response.authenticateHeader() != null) {
            builder.header(HttpHeaders.WWW_AUTHENTICATE, response.authenticateHeader());
        }
        if (response.body() == null) {
            return builder.build();
        }
        return builder.contentType(MediaType.APPLICATION_JSON).body(response.body());
    }
}
