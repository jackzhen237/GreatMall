package org.example.mall_tiny01.scheduler;

import lombok.extern.slf4j.Slf4j;
import org.example.mall_tiny01.service.DispatchService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * AI三级调度定时推进器
 *
 * 每3秒扫描一次：
 * - 新待发货订单 → 自动启动 Level1 AI派单
 * - 已有调度上下文 → 推进 Level 升级
 */
@Slf4j
@Component
public class DispatchScheduler {

    @Autowired
    private DispatchService dispatchService;

    /**
     * 每3秒推进所有调度
     */
    @Scheduled(fixedRate = 3000)
    public void tick() {
        try {
            // 推进所有活跃调度（startDispatch 已在 paySuccess 中调用，此处只推进不新建）
            dispatchService.tick();

        } catch (Exception e) {
            log.error("DispatchScheduler tick 异常", e);
        }
    }
}
