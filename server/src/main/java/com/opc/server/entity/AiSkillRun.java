package com.opc.server.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Index;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** 一次 Agent Skill 运行与确认记录。 */
@Entity
@Table(name = "t_ai_skill_run", indexes = {
        @Index(name = "idx_ai_skill_run_user", columnList = "user_id,created_at")
})
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class AiSkillRun extends BaseEntity {

    @Column(name = "run_no", nullable = false, length = 48, unique = true)
    private String runNo;

    @Column(name = "user_id", nullable = false)
    private Long userId;

    @Column(name = "session_no", length = 64)
    private String sessionNo;

    @Column(name = "skill_code", nullable = false, length = 80)
    private String skillCode;

    @Column(name = "skill_version", nullable = false)
    private Integer skillVersion;

    @Column(name = "order_id")
    private Long orderId;

    /** RUNNING / WAITING_CONFIRMATION / SUCCEEDED / FAILED */
    @Column(name = "status", nullable = false, length = 30)
    private String status;

    @Column(name = "input_message", length = 2000, nullable = false)
    private String inputMessage;

    @Column(name = "plan_json", columnDefinition = "TEXT")
    private String planJson;

    @Column(name = "result_task_id")
    private Long resultTaskId;

    @Column(name = "error_msg", length = 1000)
    private String errorMsg;

    @Column(name = "elapsed_ms")
    private Long elapsedMs;
}
