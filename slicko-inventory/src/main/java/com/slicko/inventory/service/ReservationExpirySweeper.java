
package com.slicko.inventory.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
public class ReservationExpirySweeper {

    private static final Logger log =
        LoggerFactory.getLogger(ReservationExpirySweeper.class);

    private final ReservationService reservationService;

    public ReservationExpirySweeper(
        ReservationService reservationService) {
        this.reservationService = reservationService;
    }

    @Scheduled(fixedDelay = 60000)
    public void processExpiredReservations() {

        try {
            int expiredCount = reservationService.expireReservations();

            if (expiredCount > 0) {
                log.info(
                    "Successfully expired {} inventory reservations",
                    expiredCount
                );
            }

        } catch (Exception exception) {
            log.error(
                "Failed to process expired inventory reservations",
                exception
            );
        }
    }
}
