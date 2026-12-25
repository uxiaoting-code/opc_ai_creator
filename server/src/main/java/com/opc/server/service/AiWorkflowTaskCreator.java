package com.opc.server.service;

import com.opc.server.entity.AiTask;
import com.opc.server.entity.enums.TaskType;
import com.opc.server.harness.HarnessService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.util.Map;

/**
 * 为 AI 工作流创建生成任务，并单独管理事务边界。
 *
 * <p>Harness 创建任务会校验订单、扣算力并写任务表。如果直接在工作流大事务中调用，
 * 单步校验失败会把外层事务标记为 rollback-only，即使工作流捕获异常也无法保存
 * “步骤失败”的状态，最终每轮轮询都回滚并死循环。这里使用 REQUIRES_NEW：
 * 成功时任务独立提交，失败时只回滚任务创建，工作流仍可记录明确的失败原因。
 */
@Service
public class AiWorkflowTaskCreator {

    private final HarnessService harnessService;

    public AiWorkflowTaskCreator(HarnessService harnessService) {
        this.harnessService = harnessService;
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public AiTask create(Long userId,
                         TaskType type,
                         Long skillId,
                         String prompt,
                         String negativePrompt,
                         String refImageUrl,
                         Long orderId,
                         Long providerConfigId,
                         Map<String, Object> params) {
        return harnessService.createTask(
                userId, type, skillId, prompt, negativePrompt,
                refImageUrl, orderId, providerConfigId,
                params == null ? Map.of() : params);
    }
}
