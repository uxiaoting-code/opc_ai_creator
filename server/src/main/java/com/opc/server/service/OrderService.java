package com.opc.server.service;

import com.opc.server.common.BizException;
import com.opc.server.common.ErrorCode;
import com.opc.server.common.PageResult;
import com.opc.server.dto.AcceptOrderResponse;
import com.opc.server.dto.CurrentWorkContextResponse;
import com.opc.server.dto.MarketOrderResponse;
import com.opc.server.dto.OrderAcceptanceResponse;
import com.opc.server.dto.OrderDetailResponse;
import com.opc.server.dto.SubmissionSummaryResponse;
import com.opc.server.dto.WorkbenchContextResponse;
import com.opc.server.entity.MarketOrder;
import com.opc.server.entity.OrderAcceptance;
import com.opc.server.entity.enums.AcceptanceStatus;
import com.opc.server.entity.enums.MarketOrderStatus;
import com.opc.server.entity.enums.MediaType;
import com.opc.server.repository.MarketOrderRepository;
import com.opc.server.repository.OrderAcceptanceRepository;
import com.opc.server.repository.SubmissionRepository;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ThreadLocalRandom;

/** 接单市场与工作台上下文服务（M1）。 */
@Service
public class OrderService {

    private static final int MAX_PAGE_SIZE = 50;
    private static final DateTimeFormatter NO_FORMAT = DateTimeFormatter.ofPattern("yyyyMMddHHmmss");
    private static final Set<AcceptanceStatus> BLOCKING_STATUSES = EnumSet.of(
            AcceptanceStatus.ACCEPTED,
            AcceptanceStatus.REJECTED);
    private static final Set<AcceptanceStatus> RELEASABLE_STATUSES = EnumSet.of(
            AcceptanceStatus.ACCEPTED,
            AcceptanceStatus.REJECTED);

    private final MarketOrderRepository marketOrderRepository;
    private final OrderAcceptanceRepository acceptanceRepository;
    private final SubmissionRepository submissionRepository;

    public OrderService(MarketOrderRepository marketOrderRepository,
                        OrderAcceptanceRepository acceptanceRepository,
                        SubmissionRepository submissionRepository) {
        this.marketOrderRepository = marketOrderRepository;
        this.acceptanceRepository = acceptanceRepository;
        this.submissionRepository = submissionRepository;
    }

    @Transactional(readOnly = true)
    public PageResult<MarketOrderResponse> listAvailable(
            Long userId,
            MediaType mediaType,
            int page,
            int pageSize) {
        Pageable pageable = pageRequest(page, pageSize);
        Page<MarketOrder> orders = marketOrderRepository.findAvailable(
                userId, mediaType, LocalDateTime.now(), pageable);
        return PageResult.from(orders, order -> MarketOrderResponse.from(order, null));
    }

    @Transactional
    public OrderDetailResponse getDetail(Long userId, Long orderId) {
        LocalDateTime now = LocalDateTime.now();
        cancelExpiredActiveAcceptances(userId, now);
        MarketOrder order = getOrder(orderId);
        OrderAcceptance acceptance = acceptanceRepository
                .findByOrderIdAndUserId(orderId, userId)
                .orElse(null);
        String unavailableReason = acceptUnavailableReason(userId, order, acceptance, now);
        return new OrderDetailResponse(
                MarketOrderResponse.from(order, acceptance == null ? null : acceptance.getStatus()),
                acceptance == null ? null : OrderAcceptanceResponse.from(acceptance),
                unavailableReason == null,
                unavailableReason);
    }

    @Transactional
    public PageResult<OrderAcceptanceResponse> listMyAcceptances(
            Long userId,
            AcceptanceStatus status,
            int page,
            int pageSize) {
        cancelExpiredActiveAcceptances(userId, LocalDateTime.now());
        Pageable pageable = pageRequest(page, pageSize);
        Page<OrderAcceptance> pageResult = status == null
                ? acceptanceRepository.findByUserIdOrderByCreatedAtDesc(userId, pageable)
                : acceptanceRepository.findByUserIdAndStatusOrderByCreatedAtDesc(userId, status, pageable);
        return PageResult.from(pageResult, OrderAcceptanceResponse::from);
    }

    @Transactional
    public CurrentWorkContextResponse getCurrentWork(Long userId) {
        LocalDateTime now = LocalDateTime.now();
        cancelExpiredActiveAcceptances(userId, now);
        List<OrderAcceptance> acceptances =
                acceptanceRepository.findByUserIdOrderByCreatedAtDesc(userId);

        OrderAcceptance selected = acceptances.stream()
                .filter(item -> item.getStatus() == AcceptanceStatus.ACCEPTED
                        || item.getStatus() == AcceptanceStatus.REJECTED)
                .findFirst()
                .orElseGet(() -> acceptances.stream()
                        .filter(item -> item.getStatus() == AcceptanceStatus.SUBMITTED)
                        .findFirst()
                        .orElse(null));

        boolean canAcceptNew = !hasBlockingActiveAcceptance(userId, now);
        if (selected == null) {
            return new CurrentWorkContextResponse(
                    false, null, null, null, "NONE",
                    false, false, canAcceptNew, null);
        }

        MarketOrder order = marketOrderRepository.findById(selected.getOrderId())
                .orElse(null);
        if (order == null) {
            return new CurrentWorkContextResponse(
                    false, null, null, null, "NONE",
                    false, false, canAcceptNew, "关联订单不存在");
        }

        SubmissionSummaryResponse latest = submissionRepository
                .findTopByOrderIdAndUserIdOrderBySubmittedAtDesc(order.getId(), userId)
                .map(SubmissionSummaryResponse::from)
                .orElse(null);

        boolean expired = order.isExpired(now);
        boolean closed = order.getStatus() == MarketOrderStatus.CLOSED;
        boolean canGenerate = !expired && !closed
                && (selected.getStatus() == AcceptanceStatus.ACCEPTED
                || selected.getStatus() == AcceptanceStatus.REJECTED);
        boolean canSubmit = canGenerate;
        String action;
        String reason = null;
        if (selected.getStatus() == AcceptanceStatus.ACCEPTED) {
            action = canGenerate ? "CONTINUE_CREATE" : "NONE";
            if (!canGenerate) reason = expired ? "订单已过截止时间" : "订单已关闭";
        } else if (selected.getStatus() == AcceptanceStatus.REJECTED) {
            action = canGenerate ? "RESUBMIT" : "NONE";
            if (!canGenerate) reason = expired ? "订单已过截止时间" : "订单已关闭";
        } else {
            action = "VIEW_REVIEW";
            reason = "作品已提交，等待审核";
        }
        return new CurrentWorkContextResponse(
                true,
                MarketOrderResponse.from(order, selected.getStatus()),
                OrderAcceptanceResponse.from(selected),
                latest,
                action,
                canGenerate,
                canSubmit,
                canAcceptNew,
                reason);
    }
    /**
     * 接单。
     *
     * <p>订单行使用悲观锁，确保名额扣减和接单记录创建在并发下只有成功者生效。
     */
    @Transactional
    public AcceptOrderResponse acceptOrder(Long userId, Long orderId) {
        LocalDateTime now = LocalDateTime.now();
        cancelExpiredActiveAcceptances(userId, now);

        OrderAcceptance existing = acceptanceRepository
                .findByOrderIdAndUserId(orderId, userId)
                .orElse(null);
        if (existing != null && existing.getStatus() != AcceptanceStatus.CANCELLED) {
            throw new BizException(ErrorCode.ORDER_ALREADY_ACCEPTED);
        }
        if (hasBlockingActiveAcceptance(userId, now)) {
            throw new BizException(ErrorCode.ORDER_ACTIVE_EXISTS);
        }

        MarketOrder order = marketOrderRepository.findByIdForUpdate(orderId)
                .orElseThrow(() -> new BizException(ErrorCode.ORDER_NOT_FOUND));
        validateForAccept(order, now);

        // 锁内再次检查，防止两个并发请求在加锁前都通过预检查。
        existing = acceptanceRepository
                .findByOrderIdAndUserId(orderId, userId)
                .orElse(null);
        if (existing != null && existing.getStatus() != AcceptanceStatus.CANCELLED) {
            throw new BizException(ErrorCode.ORDER_ALREADY_ACCEPTED);
        }

        order.takeOneSlot();
        marketOrderRepository.save(order);

        OrderAcceptance acceptance;
        if (existing != null) {
            // 放弃后重新接单时复用原记录，避免破坏同一用户同一订单的唯一约束。
            existing.setStatus(AcceptanceStatus.ACCEPTED);
            existing.setAcceptedAt(now);
            existing.setSubmittedAt(null);
            existing.setApprovedAt(null);
            acceptance = existing;
        } else {
            acceptance = OrderAcceptance.builder()
                    .acceptanceNo(nextAcceptanceNo())
                    .orderId(orderId)
                    .userId(userId)
                    .status(AcceptanceStatus.ACCEPTED)
                    .acceptedAt(now)
                    .build();
        }
        OrderAcceptance saved = acceptanceRepository.save(acceptance);

        return new AcceptOrderResponse(
                OrderAcceptanceResponse.from(saved),
                buildWorkbench(order, saved));
    }

    /** 放弃尚未提交的接单，释放订单名额并解除当前工作阻塞。 */
    @Transactional
    public OrderAcceptanceResponse abandonOrder(Long userId, Long orderId) {
        LocalDateTime now = LocalDateTime.now();
        MarketOrder order = marketOrderRepository.findByIdForUpdate(orderId)
                .orElseThrow(() -> new BizException(ErrorCode.ORDER_NOT_FOUND));
        OrderAcceptance acceptance = acceptanceRepository
                .findByOrderIdAndUserId(orderId, userId)
                .orElseThrow(() -> new BizException(ErrorCode.ORDER_ACCESS_DENIED));
        if (acceptance.getStatus() != AcceptanceStatus.ACCEPTED
                && acceptance.getStatus() != AcceptanceStatus.REJECTED) {
            throw new BizException(ErrorCode.ORDER_STATUS_ILLEGAL,
                    "只有制作中或驳回待修改的接单可以放弃；已提交作品请等待审核");
        }
        acceptance.setStatus(AcceptanceStatus.CANCELLED);
        order.releaseOneSlot(now);
        marketOrderRepository.save(order);
        return OrderAcceptanceResponse.from(acceptanceRepository.save(acceptance));
    }

    /** 工作台上下文。只有已接该订单的用户可以访问。 */
    @Transactional
    public WorkbenchContextResponse getWorkbench(Long userId, Long orderId) {
        LocalDateTime now = LocalDateTime.now();
        cancelExpiredActiveAcceptances(userId, now);
        MarketOrder order = getOrder(orderId);
        OrderAcceptance acceptance = acceptanceRepository
                .findByOrderIdAndUserId(orderId, userId)
                .orElseThrow(() -> new BizException(ErrorCode.ORDER_ACCESS_DENIED));
        return buildWorkbench(order, acceptance);
    }

    private WorkbenchContextResponse buildWorkbench(MarketOrder order, OrderAcceptance acceptance) {
        LocalDateTime now = LocalDateTime.now();
        boolean canGenerate = !order.isExpired(now)
                && order.getStatus() != MarketOrderStatus.CLOSED
                && (acceptance.getStatus() == AcceptanceStatus.ACCEPTED
                || acceptance.getStatus() == AcceptanceStatus.REJECTED);
        String reason = null;
        if (order.getStatus() == MarketOrderStatus.CLOSED) {
            canGenerate = false;
            reason = "订单已关闭";
        } else if (order.isExpired(now)) {
            canGenerate = false;
            reason = "订单已过截止时间";
        } else if (acceptance.getStatus() == AcceptanceStatus.SUBMITTED) {
            reason = "作品已提交，等待审核";
        } else if (acceptance.getStatus() == AcceptanceStatus.APPROVED) {
            reason = "订单已完成";
        } else if (acceptance.getStatus() == AcceptanceStatus.CANCELLED) {
            reason = "接单已取消";
        }

        return new WorkbenchContextResponse(
                MarketOrderResponse.from(order, acceptance.getStatus()),
                OrderAcceptanceResponse.from(acceptance),
                order.getMediaType(),
                submissionRepository
                        .findTopByOrderIdAndUserIdOrderBySubmittedAtDesc(order.getId(), acceptance.getUserId())
                        .map(SubmissionSummaryResponse::from)
                        .orElse(null),
                canGenerate,
                reason);
    }

    private void validateForAccept(MarketOrder order, LocalDateTime now) {
        if (order.getStatus() != MarketOrderStatus.OPEN) {
            throw new BizException(ErrorCode.ORDER_NOT_OPEN);
        }
        if (order.isExpired(now)) {
            throw new BizException(ErrorCode.ORDER_DEADLINE_PASSED);
        }
        if (order.isFull()) {
            throw new BizException(ErrorCode.ORDER_QUOTA_FULL);
        }
    }

    private String acceptUnavailableReason(
            Long userId,
            MarketOrder order,
            OrderAcceptance acceptance,
            LocalDateTime now) {
        if (order.getStatus() != MarketOrderStatus.OPEN) {
            return "当前订单不可接取";
        }
        if (order.isExpired(now)) {
            return "订单已过截止时间";
        }
        if (order.isFull()) {
            return "该订单名额已满";
        }
        if (acceptance != null && acceptance.getStatus() != AcceptanceStatus.CANCELLED) {
            return "你已经接过该订单";
        }
        if (hasBlockingActiveAcceptance(userId, now)) {
            return "你已有进行中的接单，请先完成或放弃";
        }
        return null;
    }

    private void cancelExpiredActiveAcceptances(Long userId, LocalDateTime now) {
        List<OrderAcceptance> active = acceptanceRepository.findByUserIdAndStatusIn(
                userId, RELEASABLE_STATUSES);
        boolean changed = false;
        for (OrderAcceptance acceptance : active) {
            MarketOrder order = marketOrderRepository
                    .findByIdForUpdate(acceptance.getOrderId()).orElse(null);
            if (order == null || order.isExpired(now)
                    || order.getStatus() == MarketOrderStatus.CLOSED) {
                acceptance.setStatus(AcceptanceStatus.CANCELLED);
                if (order != null) {
                    order.releaseOneSlot(now);
                    marketOrderRepository.save(order);
                }
                changed = true;
            }
        }
        if (changed) {
            acceptanceRepository.saveAll(active);
        }
    }

    private boolean hasBlockingActiveAcceptance(Long userId, LocalDateTime now) {
        List<OrderAcceptance> active = acceptanceRepository.findByUserIdAndStatusIn(
                userId, BLOCKING_STATUSES);
        for (OrderAcceptance acceptance : active) {
            MarketOrder order = marketOrderRepository.findById(acceptance.getOrderId()).orElse(null);
            if (order != null && !order.isExpired(now)
                    && order.getStatus() != MarketOrderStatus.CLOSED) {
                return true;
            }
        }
        return false;
    }

    private MarketOrder getOrder(Long orderId) {
        return marketOrderRepository.findById(orderId)
                .orElseThrow(() -> new BizException(ErrorCode.ORDER_NOT_FOUND));
    }

    private Pageable pageRequest(int page, int pageSize) {
        int safePage = Math.max(1, page);
        int safeSize = Math.min(MAX_PAGE_SIZE, Math.max(1, pageSize));
        return PageRequest.of(safePage - 1, safeSize);
    }

    private String nextAcceptanceNo() {
        int random = ThreadLocalRandom.current().nextInt(10000);
        return "OA" + LocalDateTime.now().format(NO_FORMAT) + String.format("%04d", random);
    }
}
