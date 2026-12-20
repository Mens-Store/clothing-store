package com.example.mens_clothing_store.order.service;

import com.example.mens_clothing_store.cart.CartTestData;
import com.example.mens_clothing_store.cart.model.Cart;
import com.example.mens_clothing_store.cart.repository.CartRepository;
import com.example.mens_clothing_store.catalog.model.ProductVariant;
import com.example.mens_clothing_store.common.exception.CartNotFoundException;
import com.example.mens_clothing_store.common.exception.EmptyCartException;
import com.example.mens_clothing_store.common.exception.InsufficientStockException;
import com.example.mens_clothing_store.common.exception.ProductUnavailableException;
import com.example.mens_clothing_store.delivery.model.Delivery;
import com.example.mens_clothing_store.delivery.model.DeliveryMethod;
import com.example.mens_clothing_store.inventory.dto.request.CreateReservationRequest;
import com.example.mens_clothing_store.inventory.service.InventoryReservationService;
import com.example.mens_clothing_store.order.OrderTestData;
import com.example.mens_clothing_store.order.dto.CreateOrderRequest;
import com.example.mens_clothing_store.order.mapper.OrderMapper;
import com.example.mens_clothing_store.order.model.Order;
import com.example.mens_clothing_store.order.model.OrderItem;
import com.example.mens_clothing_store.order.model.OrderStatus;
import com.example.mens_clothing_store.order.repository.OrderRepository;
import com.example.mens_clothing_store.payment.config.PaymentProperties;
import com.example.mens_clothing_store.payment.model.PaymentProvider;
import com.example.mens_clothing_store.user.model.Users;
import com.example.mens_clothing_store.user.repository.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.Optional;

import static com.example.mens_clothing_store.cart.CartTestData.addItem;
import static com.example.mens_clothing_store.cart.CartTestData.cart;
import static com.example.mens_clothing_store.cart.CartTestData.user;
import static com.example.mens_clothing_store.cart.CartTestData.variant;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class OrderServiceTest {

    private static final long USER_ID = 1L;
    private static final long VARIANT_ID = 100L;
    private static final long ORDER_ID = 100L;

    @Mock
    private OrderRepository orderRepository;

    @Mock
    private CartRepository cartRepository;

    @Mock
    private UserRepository userRepository;

    @Mock
    private InventoryReservationService reservationService;

    @Mock
    private OrderNumberGenerator orderNumberGenerator;

    private OrderService service;

    @BeforeEach
    void setUp() {
        PaymentProperties paymentProperties = new PaymentProperties(
                PaymentProvider.FAKE,
                "RUB",
                Duration.ofMinutes(30),
                60_000L
        );

        service = new OrderService(
                orderRepository,
                cartRepository,
                userRepository,
                reservationService,
                paymentProperties,
                orderNumberGenerator,
                new OrderMapper()
        );
    }

    @Test
    void createsPendingOrderWithSnapshotsAndInventoryReservations() {
        Users user = user(USER_ID, "customer@example.com");
        Cart cart = cart(user, 10L);
        ProductVariant variant = variant(VARIANT_ID, 5L, 7L, "1000.00", 5);
        addItem(cart, variant, 2, 1L);

        stubSuccessfulCreation(user, cart);

        LocalDateTime before = LocalDateTime.now();
        OrderCreationResult result = service.createPendingOrder(
                USER_ID,
                OrderTestData.courierRequest(),
                "checkout-key-1"
        );
        LocalDateTime after = LocalDateTime.now();

        assertThat(result.created()).isTrue();
        assertThat(result.orderId()).isEqualTo(ORDER_ID);

        ArgumentCaptor<Order> orderCaptor = ArgumentCaptor.forClass(Order.class);
        verify(orderRepository).saveAndFlush(orderCaptor.capture());
        Order order = orderCaptor.getValue();

        assertThat(order.getStatus()).isEqualTo(OrderStatus.PENDING_PAYMENT);
        assertThat(order.getOrderNumber()).isEqualTo("ORD-TEST-1");
        assertThat(order.getCheckoutKey()).isEqualTo("checkout-key-1");
        assertThat(order.getItemsTotal()).isEqualByComparingTo("2000.00");
        assertThat(order.getTotalAmount()).isEqualByComparingTo("2000.00");
        assertThat(order.getPaymentExpiresAt())
                .isAfterOrEqualTo(before.plusMinutes(30))
                .isBeforeOrEqualTo(after.plusMinutes(30));

        assertThat(order.getItems()).hasSize(1);
        OrderItem item = order.getItems().get(0);
        assertThat(item.getProductName()).isEqualTo("Classic Shirt");
        assertThat(item.getSku()).isEqualTo("SKU-100");
        assertThat(item.getColorName()).isEqualTo("Black");
        assertThat(item.getSizeName()).isEqualTo("M");
        assertThat(item.getUnitPrice()).isEqualByComparingTo("1000.00");
        assertThat(item.getQuantity()).isEqualTo(2);
        assertThat(item.getSubtotal()).isEqualByComparingTo("2000.00");

        Delivery delivery = order.getDelivery();
        assertThat(delivery).isNotNull();
        assertThat(delivery.getMethod()).isEqualTo(DeliveryMethod.COURIER);
        assertThat(delivery.getRecipientName()).isEqualTo("Ivan Petrov");
        assertThat(delivery.getRecipientPhone()).isEqualTo("+79991234567");
        assertThat(delivery.getCity()).isEqualTo("Moscow");
        assertThat(delivery.getStreet()).isEqualTo("Tverskaya");
        assertThat(delivery.getHouse()).isEqualTo("1");
        assertThat(delivery.getApartment()).isEqualTo("10");
        assertThat(delivery.getDeliveryCost()).isEqualByComparingTo("0");

        ArgumentCaptor<CreateReservationRequest> reservationCaptor =
                ArgumentCaptor.forClass(CreateReservationRequest.class);
        verify(reservationService).createReservation(reservationCaptor.capture());
        CreateReservationRequest reservation = reservationCaptor.getValue();
        assertThat(reservation.variantId()).isEqualTo(VARIANT_ID);
        assertThat(reservation.orderId()).isEqualTo(ORDER_ID);
        assertThat(reservation.quantity()).isEqualTo(2);
        assertThat(reservation.expiresAt()).isEqualTo(order.getPaymentExpiresAt());

        assertThat(cart.getItems()).isEmpty();
        verify(cartRepository).save(cart);
    }

    @Test
    void rejectsEmptyCart() {
        Users user = user(USER_ID, "customer@example.com");
        Cart cart = cart(user, 10L);

        when(userRepository.findById(USER_ID)).thenReturn(Optional.of(user));
        when(cartRepository.findByUserIdWithItems(USER_ID))
                .thenReturn(Optional.of(cart));

        assertThatThrownBy(() -> service.createPendingOrder(
                USER_ID,
                OrderTestData.courierRequest(),
                null
        ))
                .isInstanceOf(EmptyCartException.class)
                .hasMessage("Cart is empty");

        verify(orderRepository, never()).saveAndFlush(any());
        verifyNoInteractions(reservationService);
    }

    @Test
    void rejectsCartWhenCartDoesNotExist() {
        Users user = user(USER_ID, "customer@example.com");

        when(userRepository.findById(USER_ID)).thenReturn(Optional.of(user));
        when(cartRepository.findByUserIdWithItems(USER_ID))
                .thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.createPendingOrder(
                USER_ID,
                OrderTestData.courierRequest(),
                null
        )).isInstanceOf(CartNotFoundException.class);
    }

    @Test
    void rejectsInactiveVariant() {
        Users user = user(USER_ID, "customer@example.com");
        Cart cart = cart(user, 10L);
        ProductVariant variant = variant(VARIANT_ID, 5L, 7L, "1000.00", 5);
        addItem(cart, variant, 1, 1L);
        variant.deactivate();

        when(userRepository.findById(USER_ID)).thenReturn(Optional.of(user));
        when(cartRepository.findByUserIdWithItems(USER_ID))
                .thenReturn(Optional.of(cart));

        assertThatThrownBy(() -> service.createPendingOrder(
                USER_ID,
                OrderTestData.courierRequest(),
                null
        ))
                .isInstanceOf(ProductUnavailableException.class);

        verify(orderRepository, never()).saveAndFlush(any());
        verifyNoInteractions(reservationService);
    }

    @Test
    void rejectsInactiveProduct() {
        Users user = user(USER_ID, "customer@example.com");
        Cart cart = cart(user, 10L);
        ProductVariant variant = variant(VARIANT_ID, 5L, 7L, "1000.00", 5);
        addItem(cart, variant, 1, 1L);
        variant.getProductColor().getProduct().deactivate();

        when(userRepository.findById(USER_ID)).thenReturn(Optional.of(user));
        when(cartRepository.findByUserIdWithItems(USER_ID))
                .thenReturn(Optional.of(cart));

        assertThatThrownBy(() -> service.createPendingOrder(
                USER_ID,
                OrderTestData.courierRequest(),
                null
        ))
                .isInstanceOf(ProductUnavailableException.class);

        verify(orderRepository, never()).saveAndFlush(any());
    }

    @Test
    void rejectsInsufficientStock() {
        Users user = user(USER_ID, "customer@example.com");
        Cart cart = cart(user, 10L);
        ProductVariant variant = variant(VARIANT_ID, 5L, 7L, "1000.00", 1);
        addItem(cart, variant, 2, 1L);

        when(userRepository.findById(USER_ID)).thenReturn(Optional.of(user));
        when(cartRepository.findByUserIdWithItems(USER_ID))
                .thenReturn(Optional.of(cart));

        assertThatThrownBy(() -> service.createPendingOrder(
                USER_ID,
                OrderTestData.courierRequest(),
                null
        ))
                .isInstanceOf(InsufficientStockException.class);

        verify(orderRepository, never()).saveAndFlush(any());
        verifyNoInteractions(reservationService);
    }

    @Test
    void rejectsStockAlreadyReservedByAnotherOrder() {
        Users user = user(USER_ID, "customer@example.com");
        Cart cart = cart(user, 10L);
        ProductVariant variant = variant(VARIANT_ID, 5L, 7L, "1000.00", 2);
        variant.getInventoryBalance().reserve(1);
        addItem(cart, variant, 2, 1L);

        when(userRepository.findById(USER_ID)).thenReturn(Optional.of(user));
        when(cartRepository.findByUserIdWithItems(USER_ID))
                .thenReturn(Optional.of(cart));

        assertThatThrownBy(() -> service.createPendingOrder(
                USER_ID,
                OrderTestData.courierRequest(),
                null
        ))
                .isInstanceOf(InsufficientStockException.class);

        verify(orderRepository, never()).saveAndFlush(any());
    }

    @Test
    void usesCurrentVariantPriceWhenPriceChangedAfterAddingToCart() {
        Users user = user(USER_ID, "customer@example.com");
        Cart cart = cart(user, 10L);
        ProductVariant variant = variant(VARIANT_ID, 5L, 7L, "1000.00", 5);
        addItem(cart, variant, 2, 1L);

        variant.changePrice(new BigDecimal("1500.00"));

        stubSuccessfulCreation(user, cart);

        service.createPendingOrder(
                USER_ID,
                OrderTestData.courierRequest(),
                null
        );

        ArgumentCaptor<Order> orderCaptor = ArgumentCaptor.forClass(Order.class);
        verify(orderRepository).saveAndFlush(orderCaptor.capture());
        Order order = orderCaptor.getValue();

        assertThat(order.getItems().get(0).getUnitPrice())
                .isEqualByComparingTo("1500.00");
        assertThat(order.getItems().get(0).getSubtotal())
                .isEqualByComparingTo("3000.00");
        assertThat(order.getTotalAmount()).isEqualByComparingTo("3000.00");
    }

    @Test
    void returnsExistingOrderForRepeatedCheckoutKey() {
        Users user = user(USER_ID, "customer@example.com");
        Order existing = OrderTestData.pendingOrder(
                user,
                55L,
                "ORD-EXISTING",
                LocalDateTime.now().plusMinutes(30),
                "checkout-key-1"
        );

        when(orderRepository.findByUserIdAndCheckoutKey(
                USER_ID,
                "checkout-key-1"
        )).thenReturn(Optional.of(existing));

        OrderCreationResult result = service.createPendingOrder(
                USER_ID,
                OrderTestData.courierRequest(),
                "checkout-key-1"
        );

        assertThat(result.created()).isFalse();
        assertThat(result.orderId()).isEqualTo(55L);
        verifyNoInteractions(userRepository, cartRepository, reservationService);
        verify(orderRepository, never()).saveAndFlush(any());
    }

    @Test
    void trimsCheckoutKeyBeforeLookup() {
        Users user = user(USER_ID, "customer@example.com");
        Order existing = OrderTestData.pendingOrder(
                user,
                55L,
                "ORD-EXISTING",
                LocalDateTime.now().plusMinutes(30),
                "checkout-key-1"
        );

        when(orderRepository.findByUserIdAndCheckoutKey(
                USER_ID,
                "checkout-key-1"
        )).thenReturn(Optional.of(existing));

        OrderCreationResult result = service.createPendingOrder(
                USER_ID,
                OrderTestData.courierRequest(),
                "  checkout-key-1  "
        );

        assertThat(result.created()).isFalse();
        assertThat(result.orderId()).isEqualTo(55L);
    }

    @Test
    void rejectsIdempotencyKeyLongerThanDatabaseLimit() {
        String tooLong = "x".repeat(101);

        assertThatThrownBy(() -> service.createPendingOrder(
                USER_ID,
                OrderTestData.courierRequest(),
                tooLong
        ))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Idempotency-Key is too long");

        verifyNoInteractions(orderRepository, userRepository, cartRepository);
    }

    @Test
    void storesPickupPointSnapshot() {
        Users user = user(USER_ID, "customer@example.com");
        Cart cart = cart(user, 10L);
        ProductVariant variant = variant(VARIANT_ID, 5L, 7L, "1000.00", 5);
        addItem(cart, variant, 1, 1L);
        stubSuccessfulCreation(user, cart);

        CreateOrderRequest request = OrderTestData.pickupRequest();
        service.createPendingOrder(USER_ID, request, null);

        ArgumentCaptor<Order> orderCaptor = ArgumentCaptor.forClass(Order.class);
        verify(orderRepository).saveAndFlush(orderCaptor.capture());
        Delivery delivery = orderCaptor.getValue().getDelivery();

        assertThat(delivery.getMethod()).isEqualTo(DeliveryMethod.PICKUP_POINT);
        assertThat(delivery.getPickupPointCode()).isEqualTo("PVZ-1");
        assertThat(delivery.getPickupPointName()).isEqualTo("Pickup point 1");
        assertThat(delivery.getPickupPointAddress()).isEqualTo("Tverskaya 1");
        assertThat(delivery.getStreet()).isNull();
    }

    @Test
    void rejectsCourierDeliveryWithoutStreetAndHouse() {
        Users user = user(USER_ID, "customer@example.com");
        Cart cart = cart(user, 10L);
        ProductVariant variant = variant(VARIANT_ID, 5L, 7L, "1000.00", 5);
        addItem(cart, variant, 1, 1L);
        when(userRepository.findById(USER_ID)).thenReturn(Optional.of(user));
        when(cartRepository.findByUserIdWithItems(USER_ID))
                .thenReturn(Optional.of(cart));
        when(orderNumberGenerator.next()).thenReturn("ORD-TEST-1");

        CreateOrderRequest invalidRequest = new CreateOrderRequest(
                new com.example.mens_clothing_store.order.dto.DeliveryDetailsRequest(
                        "Ivan Petrov",
                        "+79991234567",
                        com.example.mens_clothing_store.delivery.model.DeliveryProvider.CDEK,
                        DeliveryMethod.COURIER,
                        "Russia",
                        "Moscow",
                        "Moscow",
                        "101000",
                        null,
                        null,
                        null,
                        null,
                        null,
                        null,
                        null,
                        null
                )
        );

        assertThatThrownBy(() -> service.createPendingOrder(
                USER_ID,
                invalidRequest,
                null
        ))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Courier delivery requires street and house");
    }

    @Test
    void findExistingCheckoutReturnsEmptyWithoutKey() {
        assertThat(service.findExistingCheckout(USER_ID, "  ")).isEmpty();
        verifyNoInteractions(orderRepository);
    }

    @Test
    void findExistingCheckoutReturnsOrderResult() {
        Users user = user(USER_ID, "customer@example.com");
        Order existing = OrderTestData.pendingOrder(
                user,
                55L,
                "ORD-EXISTING",
                LocalDateTime.now().plusMinutes(30),
                "checkout-key-1"
        );

        when(orderRepository.findByUserIdAndCheckoutKey(
                USER_ID,
                "checkout-key-1"
        )).thenReturn(Optional.of(existing));

        Optional<OrderCreationResult> result = service.findExistingCheckout(
                USER_ID,
                "checkout-key-1"
        );

        assertThat(result).contains(new OrderCreationResult(55L, false));
    }

    private void stubSuccessfulCreation(Users user, Cart cart) {
        when(userRepository.findById(USER_ID)).thenReturn(Optional.of(user));
        when(cartRepository.findByUserIdWithItems(USER_ID))
                .thenReturn(Optional.of(cart));
        when(orderNumberGenerator.next()).thenReturn("ORD-TEST-1");
        when(orderRepository.saveAndFlush(any(Order.class))).thenAnswer(invocation -> {
            Order order = invocation.getArgument(0);
            ReflectionTestUtils.setField(order, "id", ORDER_ID);
            return order;
        });
        when(cartRepository.save(any(Cart.class))).thenAnswer(invocation ->
                invocation.getArgument(0)
        );
    }
}
