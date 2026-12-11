package com.livingframe.business.service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Slf4j
@Component
@EnableScheduling
@RequiredArgsConstructor
public class CsTicketScheduler {

    private final CsTicketService ticketService;

    @Scheduled(fixedDelay = 10000)
    public void dispatchQueue() {
        try {
            ticketService.assignQueue();
        } catch (Exception ex) {
            log.warn("客服排队派单失败", ex);
        }
    }

    @Scheduled(fixedDelay = 30000)
    public void closeIdle() {
        try {
            ticketService.closeIdleTickets();
        } catch (Exception ex) {
            log.warn("客服超时关闭工单失败", ex);
        }
    }
}
