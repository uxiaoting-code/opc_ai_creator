package com.opc.server.entity;

import com.opc.server.entity.enums.AiWorkflowStatus;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** 固定 AI 多步骤创作工作流。 */
@Entity
@Table(name = "t_ai_creation_workflow")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class AiCreationWorkflow extends BaseEntity {

    @Column(name = "workflow_no", nullable = false, length = 64, unique = true)
    private String workflowNo;

    @Column(name = "user_id", nullable = false)
    private Long userId;

    @Column(name = "session_id")
    private Long sessionId;

    @Column(name = "order_id")
    private Long orderId;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 30)
    private AiWorkflowStatus status;

    @Column(name = "title", length = 200)
    private String title;

    @Column(name = "input_message", length = 2000, nullable = false)
    private String inputMessage;

    @Column(name = "plan_json", columnDefinition = "TEXT", nullable = false)
    private String planJson;

    @Column(name = "image_provider_config_id")
    private Long imageProviderConfigId;

    @Column(name = "image_skill_id")
    private Long imageSkillId;

    @Column(name = "video_provider_config_id")
    private Long videoProviderConfigId;

    @Column(name = "video_skill_id")
    private Long videoSkillId;

    @Column(name = "audio_provider_config_id")
    private Long audioProviderConfigId;

    @Column(name = "audio_skill_id")
    private Long audioSkillId;
    @Column(name = "image_task_id")
    private Long imageTaskId;

    @Column(name = "image_result_url", length = 2048)
    private String imageResultUrl;

    @Column(name = "wallet_snapshot_json", length = 4000)
    private String walletSnapshotJson;

    @Column(name = "audio_task_id")
    private Long audioTaskId;

    @Column(name = "audio_result_url", length = 2048)
    private String audioResultUrl;
    @Column(name = "video_task_id")
    private Long videoTaskId;

    @Column(name = "video_result_url", length = 2048)
    private String videoResultUrl;

    @Column(name = "estimated_credits", nullable = false)
    @Builder.Default
    private Integer estimatedCredits = 0;

    @Column(name = "error_msg", length = 1000)
    private String errorMsg;

    @Column(name = "deleted", nullable = false)
    @Builder.Default
    private Boolean deleted = false;
}

