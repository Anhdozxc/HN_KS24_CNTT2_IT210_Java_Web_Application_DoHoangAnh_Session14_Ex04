package com.ecommercepayment.session14_04.service;

import com.ecommercepayment.session14_04.exception.BusinessException;
import java.util.List;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
public class ReservationScheduler {

    private final ReservationService reservationService;

    public ReservationScheduler(ReservationService reservationService) {
        this.reservationService = reservationService;
    }

    // Mỗi phút quét các đơn PENDING quá hạn để hoàn kho tự động.
    @Scheduled(fixedDelay = 60_000)
    public void autoExpireReservations() {
        List<Long> expiredIds = reservationService.getExpiredPendingReservationIds();
        for (Long id : expiredIds) {
            try {
                reservationService.expireReservation(id);
            } catch (BusinessException ignored) {
                // Bỏ qua lỗi từng đơn để scheduler tiếp tục xử lý các đơn còn lại.
            }
        }
    }
}

