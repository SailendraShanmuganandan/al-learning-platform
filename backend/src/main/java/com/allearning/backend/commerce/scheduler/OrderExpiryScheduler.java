package com.allearning.backend.commerce.scheduler;

import com.allearning.backend.commerce.service.OrderExpiryService;
import com.allearning.backend.config.ScheduledJobLocks;
import net.javacrumbs.shedlock.spring.annotation.SchedulerLock;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.OffsetDateTime;

/**
 * Scheduled job to expire unpaid pending orders whose expiry window has elapsed.
 * Runs every minute, on one instance at a time (ShedLock). The service also
 * locks each order row and re-checks its status, so stock is released once even
 * if two runs ever overlap.
 */
@Component
public class OrderExpiryScheduler {

    private final OrderExpiryService orderExpiryService;

    public OrderExpiryScheduler(OrderExpiryService orderExpiryService) {
        this.orderExpiryService = orderExpiryService;
    }

    @Scheduled(cron = "${app.order.expiry-cron:0 * * * * *}")
    @SchedulerLock(
            name = ScheduledJobLocks.ORDER_EXPIRY,
            lockAtMostFor = "${app.scheduling.lock.order-expiry.at-most-for:PT5M}",
            lockAtLeastFor = "${app.scheduling.lock.order-expiry.at-least-for:PT30S}"
    )
    public void runExpiryJob() {
        orderExpiryService.expireOrdersAt(OffsetDateTime.now());
    }
}
