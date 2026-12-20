package com.example.mens_clothing_store.order.service;

import com.example.mens_clothing_store.inventory.model.InventoryReservation;
import com.example.mens_clothing_store.inventory.model.ReservationStatus;
import com.example.mens_clothing_store.inventory.repository.InventoryReservationRepository;
import com.example.mens_clothing_store.inventory.service.InventoryReservationService;
import com.example.mens_clothing_store.order.model.Order;
import com.example.mens_clothing_store.order.model.OrderStatus;
import com.example.mens_clothing_store.order.repository.OrderRepository;
import com.example.mens_clothing_store.payment.model.Payment;
import com.example.mens_clothing_store.payment.model.PaymentStatus;
import com.example.mens_clothing_store.payment.repository.PaymentRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;

/**
 * Expires unpaid orders: cancels the order, releases active inventory
 * reservations and cancels local pending payments. A late provider capture
 * for a cancelled order is handled by the confirmation flow as a refund.
 */
@Service
@RequiredArgsConstructor
public class OrderExpirationService {

    private final OrderRepository orderRepository;
    private final PaymentRepository paymentRepository;
    private final InventoryReservationRepository reservationRepository;
    private final InventoryReservationService reservationService;

    @Transactional(readOnly = true)
    public List<Long> findExpiredOrderIds(LocalDateTime now) {
        return orderRepository.findExpiredOrderIds(
                OrderStatus.PENDING_PAYMENT,
                now
        );
    }

    @Transactional
    public boolean expireOrder(Long orderId, LocalDateTime now) {
        Order order = orderRepository.findByIdForUpdate(orderId).orElse(null);

        if (order == null || !order.isPaymentExpired(now)) {
            return false;
        }

        order.cancel();

        if (order.getDelivery() != null) {
            order.getDelivery().cancel();
        }

        List<InventoryReservation> activeReservations = reservationRepository
                .findAllByOrderIdAndStatus(orderId, ReservationStatus.ACTIVE);

        for (InventoryReservation reservation : activeReservations) {
            reservationService.releaseReservation(reservation.getId());
        }

        List<Payment> pendingPayments = paymentRepository
                .findAllByOrderIdAndStatus(orderId, PaymentStatus.PENDING);

        for (Payment pending : pendingPayments) {
            Payment locked = paymentRepository
                    .findByIdForUpdate(pending.getId())
                    .orElse(null);

            if (locked != null && locked.getStatus() == PaymentStatus.PENDING) {
                locked.cancel();
            }
        }

        return true;
    }
}
