package com.example.mens_clothing_store.order.service;

import com.example.mens_clothing_store.cart.model.Cart;
import com.example.mens_clothing_store.cart.model.CartItem;
import com.example.mens_clothing_store.cart.repository.CartRepository;
import com.example.mens_clothing_store.catalog.model.Product;
import com.example.mens_clothing_store.catalog.model.ProductVariant;
import com.example.mens_clothing_store.common.exception.CartNotFoundException;
import com.example.mens_clothing_store.common.exception.EmptyCartException;
import com.example.mens_clothing_store.common.exception.InsufficientStockException;
import com.example.mens_clothing_store.common.exception.OrderNotFoundException;
import com.example.mens_clothing_store.common.exception.ProductUnavailableException;
import com.example.mens_clothing_store.delivery.model.Delivery;
import com.example.mens_clothing_store.delivery.model.DeliveryMethod;
import com.example.mens_clothing_store.inventory.dto.request.CreateReservationRequest;
import com.example.mens_clothing_store.inventory.model.InventoryBalance;
import com.example.mens_clothing_store.inventory.service.InventoryReservationService;
import com.example.mens_clothing_store.order.dto.CreateOrderRequest;
import com.example.mens_clothing_store.order.dto.DeliveryDetailsRequest;
import com.example.mens_clothing_store.order.dto.OrderResponse;
import com.example.mens_clothing_store.order.mapper.OrderMapper;
import com.example.mens_clothing_store.order.model.Order;
import com.example.mens_clothing_store.order.model.OrderItem;
import com.example.mens_clothing_store.order.repository.OrderRepository;
import com.example.mens_clothing_store.payment.config.PaymentProperties;
import com.example.mens_clothing_store.user.model.Users;
import com.example.mens_clothing_store.user.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PagedModel;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.Optional;

@Service
@RequiredArgsConstructor
public class OrderService {

    /**
     * MVP ships with free delivery. Delivery tariffs will be loaded from a
     * delivery provider adapter later; the client never supplies the price.
     */
    private static final BigDecimal MVP_DELIVERY_COST = BigDecimal.ZERO;

    private final OrderRepository orderRepository;
    private final CartRepository cartRepository;
    private final UserRepository userRepository;
    private final InventoryReservationService reservationService;
    private final PaymentProperties paymentProperties;
    private final OrderNumberGenerator orderNumberGenerator;
    private final OrderMapper orderMapper;

    @Transactional
    public OrderCreationResult createPendingOrder(
            Long userId,
            CreateOrderRequest request,
            String checkoutKey
    ) {
        if (request == null || request.delivery() == null) {
            throw new IllegalArgumentException("Delivery details are required");
        }

        String normalizedKey = normalizeCheckoutKey(checkoutKey);

        if (normalizedKey != null) {
            Optional<Order> existing = orderRepository
                    .findByUserIdAndCheckoutKey(userId, normalizedKey);

            if (existing.isPresent()) {
                return new OrderCreationResult(existing.get().getId(), false);
            }
        }

        Users user = userRepository.findById(userId)
                .orElseThrow(() -> new IllegalStateException("User not found"));

        Cart cart = cartRepository.findByUserIdWithItems(userId)
                .orElseThrow(() -> new CartNotFoundException("Cart not found"));

        if (cart.isEmpty()) {
            throw new EmptyCartException("Cart is empty");
        }

        validateCartItems(cart);

        LocalDateTime paymentExpiresAt = LocalDateTime.now()
                .plus(paymentProperties.paymentTtl());

        Order order = new Order(
                user,
                orderNumberGenerator.next(),
                paymentExpiresAt,
                normalizedKey
        );

        for (CartItem cartItem : cart.getItems()) {
            order.addItem(cartItem.getVariant(), cartItem.getQuantity());
        }

        Delivery delivery = buildDelivery(order, request.delivery());
        order.attachDelivery(delivery);
        order.setDeliveryCost(delivery.getDeliveryCost());

        Order savedOrder = orderRepository.saveAndFlush(order);

        for (OrderItem item : savedOrder.getItems()) {
            reservationService.createReservation(
                    new CreateReservationRequest(
                            item.getVariant().getId(),
                            savedOrder.getId(),
                            item.getQuantity(),
                            paymentExpiresAt
                    )
            );
        }

        cart.clear();
        cartRepository.save(cart);

        return new OrderCreationResult(savedOrder.getId(), true);
    }

    @Transactional(readOnly = true)
    public Optional<OrderCreationResult> findExistingCheckout(
            Long userId,
            String checkoutKey
    ) {
        String normalizedKey = normalizeCheckoutKey(checkoutKey);

        if (normalizedKey == null) {
            return Optional.empty();
        }

        return orderRepository.findByUserIdAndCheckoutKey(userId, normalizedKey)
                .map(order -> new OrderCreationResult(order.getId(), false));
    }

    @Transactional(readOnly = true)
    public OrderResponse getOwnedOrder(Long userId, Long orderId) {
        Order order = orderRepository.findOwnedWithDetails(orderId, userId)
                .orElseThrow(() -> new OrderNotFoundException("Order not found"));

        return orderMapper.toOrderResponse(order);
    }

    @Transactional(readOnly = true)
    public PagedModel<OrderResponse> getOwnedOrders(Long userId, Pageable pageable) {
        Page<OrderResponse> orders = orderRepository
                .findByUserIdOrderByCreatedAtDesc(userId, pageable)
                .map(orderMapper::toOrderResponse);

        return new PagedModel<>(orders);
    }

    @Transactional(readOnly = true)
    public void ensureOwned(Long userId, Long orderId) {
        if (!orderRepository.existsByIdAndUserId(orderId, userId)) {
            throw new OrderNotFoundException("Order not found");
        }
    }

    private void validateCartItems(Cart cart) {
        for (CartItem item : cart.getItems()) {
            ProductVariant variant = item.getVariant();

            if (variant == null
                    || variant.getProductColor() == null
                    || variant.getProductColor().getProduct() == null) {
                throw new ProductUnavailableException(
                        "Product variant is not available"
                );
            }

            Product product = variant.getProductColor().getProduct();

            if (!variant.isActive() || !product.isActive()) {
                throw new ProductUnavailableException(
                        "Product variant is not available: " + variant.getSku()
                );
            }

            if (variant.getPrice() == null
                    || variant.getPrice().compareTo(BigDecimal.ZERO) <= 0) {
                throw new IllegalArgumentException(
                        "Product variant has invalid price"
                );
            }

            InventoryBalance balance = variant.getInventoryBalance();

            if (balance == null
                    || balance.getAvailableQuantity() < item.getQuantity()) {
                throw new InsufficientStockException(
                        "Insufficient stock for SKU " + variant.getSku()
                );
            }
        }
    }

    private Delivery buildDelivery(Order order, DeliveryDetailsRequest details) {
        Delivery delivery = new Delivery(
                order,
                details.provider(),
                details.method(),
                details.recipientName(),
                details.recipientPhone(),
                details.country(),
                details.region(),
                details.city(),
                details.postalCode(),
                MVP_DELIVERY_COST
        );

        if (details.method() == DeliveryMethod.COURIER) {
            if (isBlank(details.street()) || isBlank(details.house())) {
                throw new IllegalArgumentException(
                        "Courier delivery requires street and house"
                );
            }

            delivery.setCourierAddress(
                    details.street(),
                    details.house(),
                    details.apartment()
            );
        } else {
            if (isBlank(details.pickupPointCode())
                    || isBlank(details.pickupPointName())
                    || isBlank(details.pickupPointAddress())) {
                throw new IllegalArgumentException(
                        "Pickup point delivery requires pickup point details"
                );
            }

            delivery.selectPickupPoint(
                    details.pickupPointCode(),
                    details.pickupPointName(),
                    details.pickupPointAddress(),
                    details.latitude(),
                    details.longitude()
            );
        }

        return delivery;
    }

    private String normalizeCheckoutKey(String checkoutKey) {
        if (checkoutKey == null || checkoutKey.isBlank()) {
            return null;
        }

        String normalized = checkoutKey.trim();

        if (normalized.length() > 100) {
            throw new IllegalArgumentException("Idempotency-Key is too long");
        }

        return normalized;
    }

    private boolean isBlank(String value) {
        return value == null || value.isBlank();
    }
}
