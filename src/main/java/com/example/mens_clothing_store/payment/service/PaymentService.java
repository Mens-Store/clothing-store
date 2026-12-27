package com.example.mens_clothing_store.payment.service;

import com.example.mens_clothing_store.common.exception.OrderNotFoundException;
import com.example.mens_clothing_store.common.exception.PaymentConflictException;
import com.example.mens_clothing_store.common.exception.PaymentGatewayException;
import com.example.mens_clothing_store.common.exception.PaymentNotFoundException;
import com.example.mens_clothing_store.common.exception.PaymentVerificationException;
import com.example.mens_clothing_store.common.exception.RefundNotAllowedException;
import com.example.mens_clothing_store.delivery.model.Delivery;
import com.example.mens_clothing_store.delivery.model.DeliveryStatus;
import com.example.mens_clothing_store.inventory.dto.request.ConsumeReservationRequest;
import com.example.mens_clothing_store.inventory.model.InventoryReservation;
import com.example.mens_clothing_store.inventory.model.ReservationStatus;
import com.example.mens_clothing_store.inventory.repository.InventoryReservationRepository;
import com.example.mens_clothing_store.inventory.service.InventoryReservationService;
import com.example.mens_clothing_store.order.model.Order;
import com.example.mens_clothing_store.order.model.OrderItem;
import com.example.mens_clothing_store.order.model.OrderStatus;
import com.example.mens_clothing_store.order.repository.OrderRepository;
import com.example.mens_clothing_store.payment.config.PaymentProperties;
import com.example.mens_clothing_store.payment.dto.PaymentResponse;
import com.example.mens_clothing_store.payment.dto.RefundResponse;
import com.example.mens_clothing_store.payment.gateway.GatewayPayment;
import com.example.mens_clothing_store.payment.mapper.PaymentMapper;
import com.example.mens_clothing_store.payment.model.Payment;
import com.example.mens_clothing_store.payment.model.PaymentStatus;
import com.example.mens_clothing_store.payment.model.Refund;
import com.example.mens_clothing_store.payment.model.RefundStatus;
import com.example.mens_clothing_store.payment.repository.PaymentRepository;
import com.example.mens_clothing_store.payment.repository.RefundRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;

/**
 * Transactional payment state operations.
 * Never calls an external payment gateway; orchestration lives in
 * {@link PaymentFlowService} and {@link RefundService}.
 */
@Service
@RequiredArgsConstructor
public class PaymentService {

    private final PaymentRepository paymentRepository;
    private final RefundRepository refundRepository;
    private final OrderRepository orderRepository;
    private final InventoryReservationRepository reservationRepository;
    private final InventoryReservationService reservationService;
    private final PaymentProperties paymentProperties;
    private final PaymentMapper paymentMapper;

    @Transactional
    public PaymentAttempt createOrGetPendingPayment(
            Long orderId,
            String requestedKey
    ) {
        String key = normalizeIdempotencyKey(requestedKey);

        Order order = orderRepository.findByIdForUpdate(orderId)
                .orElseThrow(() -> new OrderNotFoundException("Order not found"));

        if (key != null) {
            Optional<Payment> existing = paymentRepository
                    .findByIdempotencyKey(key);

            if (existing.isPresent()) {
                Payment payment = existing.get();

                if (!payment.getOrder().getId().equals(orderId)) {
                    throw new PaymentConflictException(
                            "Idempotency-Key is already used for another order"
                    );
                }

                return toAttempt(payment);
            }
        }

        if (!order.isAwaitingPayment()) {
            throw new PaymentConflictException("Order is not awaiting payment");
        }

        if (order.isPaymentExpired(LocalDateTime.now())) {
            throw new PaymentConflictException("Payment window has expired");
        }

        Optional<Payment> pending = paymentRepository
                .findFirstByOrderIdAndStatusOrderByIdDesc(
                        orderId,
                        PaymentStatus.PENDING
                );

        if (pending.isPresent()) {
            return toAttempt(pending.get());
        }

        String keyToUse = key != null
                ? key
                : order.getOrderNumber()
                        + "-pay-"
                        + (paymentRepository.countByOrderId(orderId) + 1);

        Payment payment = new Payment(
                order,
                paymentProperties.provider(),
                order.getTotalAmount(),
                paymentProperties.currency(),
                keyToUse
        );

        Payment saved = paymentRepository.save(payment);
        return toAttempt(saved);
    }

    @Transactional
    public PaymentAttempt attachGatewayDetails(
            Long paymentId,
            String externalPaymentId,
            String paymentUrl
    ) {
        Payment payment = paymentRepository.findByIdForUpdate(paymentId)
                .orElseThrow(() -> new PaymentNotFoundException("Payment not found"));

        if (payment.getStatus() != PaymentStatus.PENDING) {
            throw new PaymentConflictException("Payment is not pending");
        }

        payment.attachGatewayDetails(externalPaymentId, paymentUrl);
        return toAttempt(payment);
    }

    /**
     * Compensates a failed provider payment creation: the payment is marked
     * FAILED, the unpaid order is cancelled and its inventory is released.
     */
    @Transactional
    public void failGatewayCreation(Long paymentId) {
        Payment paymentRef = paymentRepository.findById(paymentId)
                .orElseThrow(() -> new PaymentNotFoundException("Payment not found"));

        Order order = orderRepository
                .findByIdForUpdate(paymentRef.getOrder().getId())
                .orElseThrow(() -> new OrderNotFoundException("Order not found"));

        Payment payment = paymentRepository.findByIdForUpdate(paymentId)
                .orElseThrow(() -> new PaymentNotFoundException("Payment not found"));

        if (payment.getStatus() != PaymentStatus.PENDING
                || payment.getExternalPaymentId() != null) {
            return;
        }

        payment.markAsFailed();
        cancelPendingOrder(order);
    }

    @Transactional
    public ConfirmationOutcome applyProviderResult(
            String externalPaymentId,
            GatewayPayment providerPayment
    ) {
        if (providerPayment == null || providerPayment.status() == null) {
            throw new PaymentGatewayException(
                    "Payment provider returned an empty result"
            );
        }

        Payment paymentRef = paymentRepository
                .findByExternalPaymentId(externalPaymentId)
                .orElseThrow(() -> new PaymentNotFoundException("Payment not found"));

        Order order = orderRepository
                .findByIdForUpdate(paymentRef.getOrder().getId())
                .orElseThrow(() -> new OrderNotFoundException("Order not found"));

        Payment payment = paymentRepository.findByIdForUpdate(paymentRef.getId())
                .orElseThrow(() -> new PaymentNotFoundException("Payment not found"));

        verifyProviderAmount(payment, providerPayment);

        return switch (providerPayment.status()) {
            case PENDING -> ConfirmationOutcome.PENDING;
            case FAILED, CANCELLED -> applyFailure(payment);
            case SUCCEEDED -> applySuccess(order, payment);
        };
    }

    @Transactional
    public RefundBooking reserveRefund(
            Long paymentId,
            BigDecimal amount,
            String idempotencyKey
    ) {
        if (amount == null || amount.compareTo(BigDecimal.ZERO) <= 0) {
            throw new IllegalArgumentException("Refund amount must be positive");
        }

        String key = normalizeIdempotencyKey(idempotencyKey);

        if (key == null) {
            throw new IllegalArgumentException(
                    "Idempotency-Key header is required for refunds"
            );
        }

        Payment payment = paymentRepository.findByIdForUpdate(paymentId)
                .orElseThrow(() -> new PaymentNotFoundException("Payment not found"));

        Optional<Refund> existing = refundRepository
                .findByIdempotencyKey(key);

        if (existing.isPresent()) {
            Refund refund = existing.get();
            Long existingPaymentId = refund.getPayment().getId();

            if (!existingPaymentId.equals(paymentId)
                    || refund.getAmount().compareTo(amount) != 0) {
                throw new PaymentConflictException(
                        "Idempotency-Key was already used for a different refund"
                );
            }

            return new RefundBooking(refund.getId(), true);
        }

        if (payment.getStatus() != PaymentStatus.SUCCEEDED
                && payment.getStatus() != PaymentStatus.PARTIALLY_REFUNDED) {
            throw new RefundNotAllowedException(
                    "Payment cannot be refunded in status " + payment.getStatus()
            );
        }

        if (amount.compareTo(payment.getRefundableAmount()) > 0) {
            throw new RefundNotAllowedException(
                    "Refund amount exceeds the remaining refundable amount"
            );
        }

        Refund refund = new Refund(
                payment,
                amount,
                payment.getCurrency(),
                key
        );

        payment.registerRefund(amount, LocalDateTime.now());
        Refund saved = refundRepository.save(refund);

        return new RefundBooking(saved.getId(), false);
    }

    @Transactional
    public void completeRefund(Long refundId, String externalRefundId) {
        Refund refundRef = refundRepository.findById(refundId)
                .orElseThrow(() -> new IllegalStateException("Refund not found"));

        if (refundRef.getStatus() == RefundStatus.SUCCEEDED) {
            return;
        }

        if (refundRef.getStatus() != RefundStatus.PENDING) {
            throw new IllegalStateException("Refund is not pending");
        }

        // Lock order -> payment -> refund to keep a single lock order across
        // confirmation, expiration and refund flows.
        Long paymentId = refundRef.getPayment().getId();
        Long orderId = refundRef.getPayment().getOrder().getId();

        Order order = orderRepository.findByIdForUpdate(orderId)
                .orElseThrow(() -> new OrderNotFoundException("Order not found"));

        Payment payment = paymentRepository.findByIdForUpdate(paymentId)
                .orElseThrow(() -> new PaymentNotFoundException("Payment not found"));

        Refund refund = refundRepository.findByIdForUpdate(refundId)
                .orElseThrow(() -> new IllegalStateException("Refund not found"));

        if (refund.getStatus() == RefundStatus.SUCCEEDED) {
            return;
        }

        if (refund.getStatus() != RefundStatus.PENDING) {
            throw new IllegalStateException("Refund is not pending");
        }

        refund.markAsSucceeded(externalRefundId);
        payment.recalculateRefundStatus();

        if (payment.getStatus() == PaymentStatus.REFUNDED
                && (order.getStatus() == OrderStatus.PAID
                || order.getStatus() == OrderStatus.PROCESSING
                || order.getStatus() == OrderStatus.SHIPPED
                || order.getStatus() == OrderStatus.DELIVERED)) {
            order.markAsRefunded();
        }
    }

    @Transactional
    public void failRefund(Long refundId) {
        Refund refundRef = refundRepository.findById(refundId)
                .orElseThrow(() -> new IllegalStateException("Refund not found"));

        if (refundRef.getStatus() != RefundStatus.PENDING) {
            return;
        }

        Payment payment = paymentRepository
                .findByIdForUpdate(refundRef.getPayment().getId())
                .orElseThrow(() -> new PaymentNotFoundException("Payment not found"));

        Refund refund = refundRepository.findByIdForUpdate(refundId)
                .orElseThrow(() -> new IllegalStateException("Refund not found"));

        if (refund.getStatus() != RefundStatus.PENDING) {
            return;
        }

        refund.markAsFailed();
        payment.revertRefund(refund.getAmount());
    }

    @Transactional(readOnly = true)
    public PaymentResponse getPaymentResponse(Long paymentId) {
        Payment payment = paymentRepository.findById(paymentId)
                .orElseThrow(() -> new PaymentNotFoundException("Payment not found"));

        return paymentMapper.toResponse(payment);
    }

    @Transactional(readOnly = true)
    public PaymentResponse getPaymentByExternalId(String externalPaymentId) {
        Payment payment = paymentRepository
                .findByExternalPaymentId(externalPaymentId)
                .orElseThrow(() -> new PaymentNotFoundException("Payment not found"));

        return paymentMapper.toResponse(payment);
    }

    @Transactional(readOnly = true)
    public PaymentResponse getLatestPaymentForOrder(
            Long userId,
            Long orderId
    ) {
        if (!orderRepository.existsByIdAndUserId(orderId, userId)) {
            throw new OrderNotFoundException("Order not found");
        }

        Payment payment = paymentRepository
                .findFirstByOrderIdOrderByIdDesc(orderId)
                .orElseThrow(() -> new PaymentNotFoundException(
                        "Payment not found"
                ));

        return paymentMapper.toResponse(payment);
    }

    @Transactional(readOnly = true)
    public Optional<PaymentResponse> findLatestPayment(Long orderId) {
        return paymentRepository.findFirstByOrderIdOrderByIdDesc(orderId)
                .map(paymentMapper::toResponse);
    }

    @Transactional(readOnly = true)
    public List<Long> findPendingRefundIds() {
        return refundRepository.findAllByStatus(RefundStatus.PENDING)
                .stream()
                .map(Refund::getId)
                .toList();
    }

    @Transactional(readOnly = true)
    public RefundResponse getRefundResponse(Long refundId) {
        Refund refund = refundRepository.findById(refundId)
                .orElseThrow(() -> new IllegalStateException("Refund not found"));

        return paymentMapper.toResponse(refund);
    }

    @Transactional(readOnly = true)
    public RefundGatewayData getRefundGatewayData(Long refundId) {
        Refund refund = refundRepository.findById(refundId)
                .orElseThrow(() -> new IllegalStateException("Refund not found"));

        Payment payment = refund.getPayment();

        if (payment.getExternalPaymentId() == null
                || payment.getExternalPaymentId().isBlank()) {
            throw new PaymentGatewayException(
                    "Payment has no external provider identifier"
            );
        }

        return new RefundGatewayData(
                refund.getIdempotencyKey(),
                payment.getExternalPaymentId(),
                refund.getAmount(),
                refund.getCurrency()
        );
    }

    @Transactional(readOnly = true)
    public Long findRefundablePaymentId(Long orderId) {
        if (!orderRepository.existsById(orderId)) {
            throw new OrderNotFoundException("Order not found");
        }

        Payment payment = paymentRepository
                .findFirstByOrderIdAndStatusInOrderByIdDesc(
                        orderId,
                        List.of(
                                PaymentStatus.SUCCEEDED,
                                PaymentStatus.PARTIALLY_REFUNDED,
                                PaymentStatus.REFUNDED
                        )
                )
                .orElseThrow(() -> new RefundNotAllowedException(
                        "Order has no refundable payment"
                ));

        return payment.getId();
    }

    private ConfirmationOutcome applyFailure(Payment payment) {
        if (payment.getStatus() == PaymentStatus.PENDING) {
            payment.markAsFailed();
            return ConfirmationOutcome.FAILED;
        }

        if (payment.getStatus() == PaymentStatus.FAILED
                || payment.getStatus() == PaymentStatus.CANCELLED) {
            return ConfirmationOutcome.FAILED;
        }

        // Already captured or refunded: ignore a stale provider failure.
        return ConfirmationOutcome.ALREADY_CONFIRMED;
    }

    private ConfirmationOutcome applySuccess(Order order, Payment payment) {
        if (payment.getStatus() == PaymentStatus.SUCCEEDED
                || payment.getStatus() == PaymentStatus.PARTIALLY_REFUNDED
                || payment.getStatus() == PaymentStatus.REFUNDED) {
            return ConfirmationOutcome.ALREADY_CONFIRMED;
        }

        LocalDateTime now = LocalDateTime.now();

        List<InventoryReservation> reservations =
                reservationRepository.findAllByOrderId(order.getId());

        if (canFulfillOrder(order, reservations, now)) {
            if (payment.getStatus() == PaymentStatus.PENDING) {
                payment.markAsSucceeded();
            } else {
                payment.markAsSucceededLate();
            }

            order.markAsPaid();
            consumeReservations(order, reservations);

            return ConfirmationOutcome.CONFIRMED;
        }

        // Late capture after order expiry/cancellation: never move a
        // CANCELLED order back to PAID, refund the captured money instead.
        payment.markAsSucceededLate();

        if (order.getStatus() == OrderStatus.PENDING_PAYMENT) {
            cancelPendingOrder(order);
        }

        return ConfirmationOutcome.REFUND_REQUIRED;
    }

    private boolean canFulfillOrder(
            Order order,
            List<InventoryReservation> reservations,
            LocalDateTime now
    ) {
        if (order.getStatus() != OrderStatus.PENDING_PAYMENT) {
            return false;
        }

        if (order.isPaymentExpired(now)) {
            return false;
        }

        if (order.getItems().isEmpty()) {
            return false;
        }

        for (OrderItem item : order.getItems()) {
            boolean covered = reservations.stream().anyMatch(reservation ->
                    reservation.getStatus() == ReservationStatus.ACTIVE
                            && reservation.getExpiresAt().isAfter(now)
                            && reservation.getVariant().getId()
                                    .equals(item.getVariant().getId())
                            && reservation.getQuantity()
                                    .equals(item.getQuantity())
            );

            if (!covered) {
                return false;
            }
        }

        return true;
    }

    private void consumeReservations(
            Order order,
            List<InventoryReservation> reservations
    ) {
        Map<Long, BigDecimal> salePrices = order.getItems()
                .stream()
                .collect(Collectors.toMap(
                        item -> item.getVariant().getId(),
                        OrderItem::getUnitPrice
                ));

        for (InventoryReservation reservation : reservations) {
            if (reservation.getStatus() != ReservationStatus.ACTIVE) {
                continue;
            }

            BigDecimal salePrice = salePrices.get(
                    reservation.getVariant().getId()
            );

            if (salePrice == null) {
                continue;
            }

            reservationService.consumeReservation(
                    reservation.getId(),
                    new ConsumeReservationRequest(salePrice)
            );
        }
    }

    private void cancelPendingOrder(Order order) {
        if (order.getStatus() != OrderStatus.PENDING_PAYMENT) {
            return;
        }

        order.cancel();

        Delivery delivery = order.getDelivery();

        if (delivery != null
                && delivery.getStatus() != DeliveryStatus.DELIVERED
                && delivery.getStatus() != DeliveryStatus.RETURNED) {
            delivery.cancel();
        }

        List<InventoryReservation> activeReservations = reservationRepository
                .findAllByOrderIdAndStatus(
                        order.getId(),
                        ReservationStatus.ACTIVE
                );

        for (InventoryReservation reservation : activeReservations) {
            reservationService.releaseReservation(reservation.getId());
        }

        List<Payment> pendingPayments = paymentRepository
                .findAllByOrderIdAndStatus(
                        order.getId(),
                        PaymentStatus.PENDING
                );

        for (Payment pending : pendingPayments) {
            Payment locked = paymentRepository
                    .findByIdForUpdate(pending.getId())
                    .orElse(null);

            if (locked != null && locked.getStatus() == PaymentStatus.PENDING) {
                locked.cancel();
            }
        }
    }

    private void verifyProviderAmount(
            Payment payment,
            GatewayPayment providerPayment
    ) {
        if (providerPayment.amount() == null
                || providerPayment.amount().compareTo(payment.getAmount()) != 0) {
            throw new PaymentVerificationException(
                    "Provider payment amount does not match"
            );
        }

        if (providerPayment.currency() == null
                || !providerPayment.currency().trim()
                        .equalsIgnoreCase(payment.getCurrency())) {
            throw new PaymentVerificationException(
                    "Provider payment currency does not match"
            );
        }
    }

    private PaymentAttempt toAttempt(Payment payment) {
        return new PaymentAttempt(
                payment.getId(),
                payment.getOrder().getId(),
                payment.getOrder().getOrderNumber(),
                payment.getProvider(),
                payment.getAmount(),
                payment.getCurrency(),
                payment.getIdempotencyKey(),
                payment.getStatus(),
                payment.getExternalPaymentId(),
                payment.getPaymentUrl()
        );
    }

    private String normalizeIdempotencyKey(String key) {
        if (key == null || key.isBlank()) {
            return null;
        }

        String normalized = key.trim();

        if (normalized.length() > 100) {
            throw new IllegalArgumentException("Idempotency-Key is too long");
        }

        return normalized;
    }
}
