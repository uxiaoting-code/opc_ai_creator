package com.opc.server.dto;

import com.opc.server.entity.WalletTransaction;
import com.opc.server.entity.enums.WalletTransactionType;

import java.time.LocalDateTime;

/** 现金钱包流水响应。 */
public record WalletTransactionResponse(
        Long id,
        String transactionNo,
        WalletTransactionType type,
        String typeLabel,
        Long amountFen,
        Long withdrawableDeltaFen,
        Long balanceBeforeFen,
        Long balanceAfterFen,
        String referenceType,
        Long referenceId,
        String description,
        LocalDateTime createdAt
) {

    public static WalletTransactionResponse from(WalletTransaction transaction) {
        Long delta = withdrawableDelta(transaction.getType(), transaction.getAmountFen());
        Long after = transaction.getBalanceAfterFen();
        return new WalletTransactionResponse(
                transaction.getId(),
                transaction.getTransactionNo(),
                transaction.getType(),
                transaction.getType() == null ? null : transaction.getType().getLabel(),
                transaction.getAmountFen(),
                delta,
                after == null ? null : after - delta,
                after,
                transaction.getReferenceType(),
                transaction.getReferenceId(),
                transaction.getDescription(),
                transaction.getCreatedAt());
    }

    /** 该流水对可提现余额的实际影响；提现成功只结算冻结资金，不再扣减可提现余额。 */
    private static long withdrawableDelta(WalletTransactionType type, Long amountFen) {
        long amount = amountFen == null ? 0L : amountFen;
        if (type == null) {
            return 0L;
        }
        return switch (type) {
            case ORDER_INCOME, WITHDRAW_REFUND, MANUAL_ADJUST -> amount;
            case WITHDRAW_FREEZE -> -amount;
            case WITHDRAW_SUCCESS -> 0L;
        };
    }
}
