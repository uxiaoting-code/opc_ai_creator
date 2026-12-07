package com.opc.server.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** 一次 AI 工具调用的审计记录。 */
@Entity
@Table(name = "t_ai_tool_call")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class AiToolCallLog extends BaseEntity {

    @Column(name = "session_id", nullable = false)
    private Long sessionId;

    @Column(name = "user_id", nullable = false)
    private Long userId;

    @Column(name = "tool_name", nullable = false, length = 100)
    private String toolName;

    @Column(name = "input_json", length = 4000)
    private String inputJson;

    @Column(name = "output_json", length = 4000)
    private String outputJson;

    @Column(name = "success", nullable = false)
    @Builder.Default
    private Boolean success = false;

    @Column(name = "elapsed_ms")
    private Long elapsedMs;

    @Column(name = "error_msg", length = 1000)
    private String errorMsg;
}