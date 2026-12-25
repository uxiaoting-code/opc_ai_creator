package com.opc.server.service;

import com.opc.server.dto.AiAssistantOptionsResponse;
import com.opc.server.dto.AiAssistantResponse;
import com.opc.server.dto.AiChatRequest;
import com.opc.server.dto.AiChatResponse;
import com.opc.server.dto.AiModelOptionResponse;
import com.opc.server.dto.AiRecentOrderResponse;
import com.opc.server.dto.AiRecentWorkResponse;
import com.opc.server.dto.AiSkillOptionResponse;
import com.opc.server.dto.AiWorkflowPlanRequest;
import com.opc.server.dto.AiWorkflowResponse;
import com.opc.server.dto.MarketOrderResponse;
import com.opc.server.dto.OrderAcceptanceResponse;
import com.opc.server.dto.OrderDetailResponse;
import com.opc.server.entity.enums.SkillType;
import com.opc.server.repository.AiProviderConfigRepository;
import com.opc.server.repository.SkillRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Locale;

/** AI 助手统一入口：负责意图分流、上下文目录和会话复用。 */
@Service
public class AiAssistantService {

    private static final int RECENT_LIMIT = 8;

    private final AiConversationService conversationService;
    private final AiCreationWorkflowService workflowService;
    private final WorkService workService;
    private final OrderService orderService;
    private final AiProviderConfigRepository providerRepository;
    private final SkillRepository skillRepository;

    public AiAssistantService(AiConversationService conversationService,
                              AiCreationWorkflowService workflowService,
                              WorkService workService,
                              OrderService orderService,
                              AiProviderConfigRepository providerRepository,
                              SkillRepository skillRepository) {
        this.conversationService = conversationService;
        this.workflowService = workflowService;
        this.workService = workService;
        this.orderService = orderService;
        this.providerRepository = providerRepository;
        this.skillRepository = skillRepository;
    }

    @Transactional
    public AiAssistantOptionsResponse options(Long userId) {
        List<AiRecentOrderResponse> recentOrders =
                orderService.listMyAcceptances(userId, null, 1, 6).list().stream()
                        .map(item -> recentOrder(userId, item))
                        .filter(item -> item != null)
                        .toList();
        return new AiAssistantOptionsResponse(
                orderService.getCurrentWork(userId),
                models("CHAT"),
                models("IMAGE"),
                models("VIDEO"),
                models("AUDIO"),
                skills(SkillType.TEXT_TO_IMAGE),
                skills(SkillType.IMAGE_TO_VIDEO),
                skills(SkillType.TEXT_TO_AUDIO),
                recentWorks(userId),
                recentOrders,
                orderService.listAvailable(userId, null, 1, 6).list()
        );
    }

    public AiAssistantResponse respond(Long userId, AiWorkflowPlanRequest request) {
        String sessionNo = conversationService.ensureSession(
                userId, request.sessionNo(), request.chatProviderConfigId(), request.message());
        AiWorkflowPlanRequest scoped = withSession(request, sessionNo);

        boolean create = wantsCreate(request.message());
        boolean referenceHint = referencesRecentWork(request.message());
        List<AiRecentWorkResponse> candidateWorks = recentWorks(userId).stream()
                .filter(work -> "IMAGE".equalsIgnoreCase(work.type()))
                .toList();

        if (create && referenceHint && scoped.referenceWorkId() == null) {
            if (candidateWorks.size() == 1) {
                scoped = withReferenceWork(scoped, candidateWorks.get(0).id());
            } else if (candidateWorks.isEmpty()) {
                return AiAssistantResponse.clarify(
                        sessionNo,
                        "还没有可用于作为视频参考的图片作品。请先生成一张图片，或上传参考图后再试。",
                        candidateWorks);
            } else if (referencesLatestWork(request.message())) {
                // “基于这个 / 刚才那张 / 上面这张”在对话里明确指代最近一次结果，
                // 直接复用最新图片，避免规划器误以为没有参考图而重新生成一张。
                scoped = withReferenceWork(scoped, candidateWorks.get(0).id());
            } else {
                return AiAssistantResponse.clarify(
                        sessionNo,
                        "我找到了多张最近作品。请先在“参考作品”中选择一张，再让我生成视频。",
                        candidateWorks);
            }
        }

        scoped = enrichRecentOrderContext(userId, scoped);
        if (create) {
            AiWorkflowResponse workflow = workflowService.createPlan(userId, scoped);
            return AiAssistantResponse.plan(sessionNo, workflow, candidateWorks);
        }

        AiChatResponse chat = conversationService.chat(userId, new AiChatRequest(
                sessionNo,
                request.chatProviderConfigId(),
                request.orderId(),
                request.message()
        ));
        return AiAssistantResponse.chat(chat, candidateWorks);
    }

    private AiRecentOrderResponse recentOrder(Long userId, OrderAcceptanceResponse acceptance) {
        try {
            OrderDetailResponse detail = orderService.getDetail(userId, acceptance.orderId());
            return AiRecentOrderResponse.from(detail.order(), acceptance.status());
        } catch (Exception ignored) {
            return null;
        }
    }

    private List<AiRecentWorkResponse> recentWorks(Long userId) {
        return workService.listMyWorks(userId, 1, RECENT_LIMIT, RECENT_LIMIT).stream()
                .map(AiRecentWorkResponse::from)
                .toList();
    }

    private List<AiModelOptionResponse> models(String type) {
        return providerRepository
                .findByTypeAndOnlineTrueAndDeletedFalseOrderBySortOrderAscIdAsc(type)
                .stream()
                .map(AiModelOptionResponse::from)
                .toList();
    }

    private List<AiSkillOptionResponse> skills(SkillType type) {
        return skillRepository.findByStatusAndTypeOrderBySortOrderAscIdAsc(1, type).stream()
                .map(AiSkillOptionResponse::from)
                .toList();
    }

    private AiWorkflowPlanRequest enrichRecentOrderContext(Long userId,
                                                         AiWorkflowPlanRequest request) {
        if (request.orderId() != null
                || (request.referenceOrderId() == null
                && !mentionsOrderContext(request.message()))) {
            return request;
        }
        String context = recentOrderContext(userId, request.referenceOrderId());
        if (context == null) return request;
        String message = request.message() + "\n\n[最近商单参考]\n" + context;
        if (message.length() > 1900) message = message.substring(0, 1900);
        return new AiWorkflowPlanRequest(
                message, request.sessionNo(), request.orderId(),
                request.chatProviderConfigId(),
                request.imageProviderConfigId(), request.imageSkillId(),
                request.videoProviderConfigId(), request.videoSkillId(),
                request.audioProviderConfigId(), request.audioSkillId(),
                request.referenceWorkId(), request.referenceOrderId(),
                request.durationSeconds());
    }

    private String recentOrderContext(Long userId, Long requestedOrderId) {
        if (requestedOrderId != null) {
            try {
                return orderContext(orderService.getDetail(userId, requestedOrderId));
            } catch (Exception ignored) {
                return null;
            }
        }
        for (OrderAcceptanceResponse acceptance :
                orderService.listMyAcceptances(userId, null, 1, 3).list()) {
            try {
                OrderDetailResponse detail = orderService.getDetail(userId, acceptance.orderId());
                return orderContext(detail);
            } catch (Exception ignored) {
                // Try the next order.
            }
        }
        List<MarketOrderResponse> available =
                orderService.listAvailable(userId, null, 1, 1).list();
        return available.isEmpty() ? null : orderContext(available.get(0));
    }

    private String orderContext(OrderDetailResponse detail) {
        return orderContext(detail.order());
    }

    private String orderContext(MarketOrderResponse order) {
        String requirements = order.requirements().isEmpty()
                ? "无额外要求"
                : String.join("；", order.requirements());
        return "标题：" + order.title()
                + "\n品牌：" + order.brandName()
                + "\n描述：" + order.description()
                + "\n媒体类型：" + order.mediaType()
                + "\n要求：" + requirements
                + "\n截止时间：" + order.deadlineAt();
    }

    private boolean wantsCreate(String message) {
        String lower = message.toLowerCase(Locale.ROOT);
        String normalized = lower
                .replace("生成任务", "")
                .replace("生成记录", "")
                .replace("任务生成状态", "")
                .replace("最近生成", "");
        return containsAny(normalized, "生成", "制作", "做一", "做张", "做图", "出图",
                "来一张", "帮我做", "创作", "画一", "图片", "主图", "海报",
                "图像", "视频", "动图", "动画", "音频", "配音", "语音", "tts");
    }

    private boolean referencesRecentWork(String message) {
        String lower = message.toLowerCase(Locale.ROOT);
        return containsAny(lower, "最近作品", "刚才", "上一条", "上一个作品", "那张图",
                "这张图", "参考图", "以图", "基于这个作品", "这个作品", "最近生成",
                "最近的图", "刚才生成", "刚刚", "上面这张", "上面的图", "这个结果",
                "这张结果", "基于这个", "基于它", "基于刚才", "用这个", "用这张",
                "用刚才", "把这张", "把这个", "根据这个", "根据这张",
                "按照这个", "按照这张", "照着这个");
    }

    private boolean referencesLatestWork(String message) {
        String lower = message.toLowerCase(Locale.ROOT);
        return containsAny(lower, "刚才", "刚刚", "上一条", "上一个作品",
                "上面这张", "上面的图", "这个结果", "这张结果", "基于这个",
                "基于它", "基于刚才", "用这个", "用这张", "用刚才", "把这张",
                "把这个", "根据这个", "根据这张", "按照这个", "按照这张",
                "照着这个", "刚生成");
    }

    private boolean mentionsOrderContext(String message) {
        String lower = message.toLowerCase(Locale.ROOT);
        return containsAny(lower, "最近商单", "最近订单", "参考订单", "按订单",
                "订单要求", "商单要求");
    }

    private AiWorkflowPlanRequest withSession(AiWorkflowPlanRequest request, String sessionNo) {
        return new AiWorkflowPlanRequest(
                request.message(), sessionNo, request.orderId(), request.chatProviderConfigId(),
                request.imageProviderConfigId(), request.imageSkillId(),
                request.videoProviderConfigId(), request.videoSkillId(),
                request.audioProviderConfigId(), request.audioSkillId(),
                request.referenceWorkId(), request.referenceOrderId(),
                request.durationSeconds());
    }

    private AiWorkflowPlanRequest withReferenceWork(AiWorkflowPlanRequest request, Long workId) {
        return new AiWorkflowPlanRequest(
                request.message(), request.sessionNo(), request.orderId(),
                request.chatProviderConfigId(),
                request.imageProviderConfigId(), request.imageSkillId(),
                request.videoProviderConfigId(), request.videoSkillId(),
                request.audioProviderConfigId(), request.audioSkillId(),
                workId, request.referenceOrderId(), request.durationSeconds());
    }

    private static boolean containsAny(String text, String... values) {
        for (String value : values) {
            if (text.contains(value)) return true;
        }
        return false;
    }
}
