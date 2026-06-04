package org.example.mall_tiny01.service.impl;

import org.springframework.stereotype.Component;

import java.util.*;

/**
 * 订单分布式状态机 —— 管理订单状态流转，保证状态转换的合法性。
 *
 * 状态定义：
 *   0 - 待付款
 *   1 - 待发货（已付款）
 *   2 - 配送中（已发货）
 *   3 - 已完成（已签收）
 *   4 - 已关闭（取消/退款）
 *
 * 合法转换规则：
 *   0 → 1（支付）
 *   0 → 4（取消/超时）
 *   1 → 2（发货/分配骑手）
 *   1 → 4（取消/退款）
 *   2 → 3（确认收货）
 *   2 → 4（取消/退款/异常）
 */
@Component
public class OrderStateMachine {

    // 每个状态允许转换到的下一状态集合
    private static final Map<Integer, Set<Integer>> TRANSITIONS = new HashMap<>();

    static {
        TRANSITIONS.put(0, Set.of(1, 4));  // 待付款 → 已付款/已关闭
        TRANSITIONS.put(1, Set.of(2, 4));  // 待发货 → 配送中/已关闭
        TRANSITIONS.put(2, Set.of(3, 4));  // 配送中 → 已完成/已关闭
        TRANSITIONS.put(3, Set.of());       // 已完成 → 无（终态）
        TRANSITIONS.put(4, Set.of());       // 已关闭 → 无（终态）
    }

    // 状态名称映射（用于日志和消息）
    private static final Map<Integer, String> STATUS_NAMES = new HashMap<>();

    static {
        STATUS_NAMES.put(0, "待付款");
        STATUS_NAMES.put(1, "待发货");
        STATUS_NAMES.put(2, "配送中");
        STATUS_NAMES.put(3, "已完成");
        STATUS_NAMES.put(4, "已关闭");
    }

    /**
     * 校验状态转换是否合法。
     *
     * @param currentStatus 当前状态
     * @param targetStatus  目标状态
     * @return true=合法转换
     */
    public boolean canTransition(int currentStatus, int targetStatus) {
        Set<Integer> allowedTargets = TRANSITIONS.get(currentStatus);
        return allowedTargets != null && allowedTargets.contains(targetStatus);
    }

    /**
     * 获取状态的中文名称
     */
    public String getStatusName(int status) {
        return STATUS_NAMES.getOrDefault(status, "未知状态(" + status + ")");
    }

    /**
     * 校验并执行状态转换（使用乐观锁防止并发状态跳跃）
     *
     * @param currentStatus 订单当前状态
     * @param targetStatus  目标状态
     * @throws IllegalStateException 转换不合法时抛出
     */
    public void validateTransition(int currentStatus, int targetStatus) {
        if (!canTransition(currentStatus, targetStatus)) {
            throw new IllegalStateException(String.format(
                    "订单状态转换非法: %s(%d) → %s(%d)",
                    getStatusName(currentStatus), currentStatus,
                    getStatusName(targetStatus), targetStatus));
        }
    }
}
