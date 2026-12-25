package com.opc.server.service;

import com.opc.server.entity.AiCreationWorkflow;
import com.opc.server.entity.enums.AiWorkflowStatus;
import com.opc.server.repository.AiCreationWorkflowRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.util.List;

/** 独立轮询 AI 创作工作流，避免在同一 Bean 内调用事务方法导致代理失效。 */
@Component
public class AiCreationWorkflowScheduler {

    private static final Logger log = LoggerFactory.getLogger(AiCreationWorkflowScheduler.class);

    private final AiCreationWorkflowRepository workflowRepository;
    private final AiCreationWorkflowService workflowService;

    public AiCreationWorkflowScheduler(AiCreationWorkflowRepository workflowRepository,
                                       AiCreationWorkflowService workflowService) {
        this.workflowRepository = workflowRepository;
        this.workflowService = workflowService;
    }

    @Scheduled(fixedDelayString = "${opc.ai.workflow.poll-interval-ms:3000}")
    public void poll() {
        List<AiCreationWorkflow> workflows = workflowRepository.findByStatusInAndDeletedFalse(
                List.of(AiWorkflowStatus.WAITING_TASK, AiWorkflowStatus.WAITING_IMAGE, AiWorkflowStatus.WAITING_VIDEO));
        for (AiCreationWorkflow workflow : workflows) {
            try {
                workflowService.advanceFromTask(workflow.getId());
            } catch (Exception e) {
                log.warn("推进 AI 工作流失败 workflowNo={} message={}",
                        workflow.getWorkflowNo(), e.getMessage());
            }
        }
    }

    /**
     * If a failed task is retried and later succeeds (for example through the
     * video fallback), recover its workflow card instead of leaving it stuck
     * on the old FAILED state.
     */
    @Scheduled(fixedDelayString = "${opc.ai.workflow.recovery-interval-ms:15000}")
    public void recoverRetriedFailures() {
        List<AiCreationWorkflow> workflows = workflowRepository.findByStatusInAndDeletedFalse(
                List.of(AiWorkflowStatus.FAILED));
        for (AiCreationWorkflow workflow : workflows) {
            try {
                workflowService.advanceFromTask(workflow.getId());
            } catch (Exception e) {
                log.warn("恢复重试后的 AI 工作流失败 workflowNo={} message={}",
                        workflow.getWorkflowNo(), e.getMessage());
            }
        }
    }
}
