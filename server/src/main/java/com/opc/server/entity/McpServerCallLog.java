package com.opc.server.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** 外部 MCP 调用审计。 */
@Entity
@Table(name = "t_mcp_server_call_log")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class McpServerCallLog extends BaseEntity {

    @Column(name = "user_id", nullable = false)
    private Long userId;

    @Column(name = "token_id", nullable = false)
    private Long tokenId;

    @Column(name = "tool_name", nullable = false, length = 100)
    private String toolName;

    @Column(name = "input_json", length = 4000)
    private String inputJson;

    @Column(name = "success", nullable = false)
    private Boolean success;

    @Column(name = "elapsed_ms")
    private Long elapsedMs;

    @Column(name = "error_msg", length = 1000)
    private String errorMsg;
}
