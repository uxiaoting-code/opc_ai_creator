package com.opc.server.entity;

import com.opc.server.entity.enums.AiWorkflowStepStatus;
import com.opc.server.entity.enums.AiWorkflowStepType;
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

import java.time.LocalDateTime;

/** AI 创作工作流中的单个固定步骤。 */
@Entity
@Table(name = "t_ai_creation_workflow_step")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class AiCreationWorkflowStep extends BaseEntity {

    @Column(name = "workflow_id", nullable = false)
    private Long workflowId;

    @Column(name = "step_key", nullable = false, length = 50)
    private String stepKey;

    @Column(name = "depends_on_json", length = 1000)
    private String dependsOnJson;
    @Column(name = "step_no", nullable = false)
    private Integer stepNo;

    @Enumerated(EnumType.STRING)
    @Column(name = "step_type", nullable = false, length = 30)
    private AiWorkflowStepType stepType;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 20)
    private AiWorkflowStepStatus status;

    @Column(name = "input_json", columnDefinition = "TEXT")
    private String inputJson;

    @Column(name = "output_json", columnDefinition = "TEXT")
    private String outputJson;

    @Column(name = "related_task_id")
    private Long relatedTaskId;

    @Column(name = "error_msg", length = 1000)
    private String errorMsg;

    @Column(name = "started_at")
    private LocalDateTime startedAt;

    @Column(name = "finished_at")
    private LocalDateTime finishedAt;
}
