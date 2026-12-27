package com.example.mens_clothing_store.order;

import com.example.mens_clothing_store.analytics.dto.TopProductResponse;
import com.example.mens_clothing_store.analytics.dto.TopProductsPageResponse;
import com.example.mens_clothing_store.analytics.model.ProductAnalyticsType;
import com.example.mens_clothing_store.analytics.service.ProductAnalyticsService;
import com.example.mens_clothing_store.cart.model.Cart;
import com.example.mens_clothing_store.cart.repository.CartRepository;
import com.example.mens_clothing_store.catalog.dto.request.ProductColorCreateRequest;
import com.example.mens_clothing_store.catalog.dto.request.ProductCreateRequest;
import com.example.mens_clothing_store.catalog.dto.request.ProductVariantCreateRequest;
import com.example.mens_clothing_store.catalog.dto.response.ProductResponse;
import com.example.mens_clothing_store.catalog.model.Category;
import com.example.mens_clothing_store.catalog.model.Color;
import com.example.mens_clothing_store.catalog.model.ProductVariant;
import com.example.mens_clothing_store.catalog.model.Size;
import com.example.mens_clothing_store.catalog.repository.CategoryRepository;
import com.example.mens_clothing_store.catalog.repository.ColorRepository;
import com.example.mens_clothing_store.catalog.repository.ProductVariantRepository;
import com.example.mens_clothing_store.catalog.repository.SizeRepository;
import com.example.mens_clothing_store.catalog.service.ProductService;
import com.example.mens_clothing_store.config.TestContainersConfiguration;
import com.example.mens_clothing_store.inventory.dto.request.InventoryOperationRequest;
import com.example.mens_clothing_store.inventory.model.InventoryBalance;
import com.example.mens_clothing_store.inventory.model.InventoryMovement;
import com.example.mens_clothing_store.inventory.model.InventoryMovementType;
import com.example.mens_clothing_store.inventory.model.InventoryReservation;
import com.example.mens_clothing_store.inventory.model.ReservationStatus;
import com.example.mens_clothing_store.inventory.repository.InventoryBalanceRepository;
import com.example.mens_clothing_store.inventory.repository.InventoryMovementRepository;
import com.example.mens_clothing_store.inventory.repository.InventoryReservationRepository;
import com.example.mens_clothing_store.inventory.service.InventoryBalanceService;
import com.example.mens_clothing_store.order.dto.CheckoutResponse;
import com.example.mens_clothing_store.order.model.Order;
import com.example.mens_clothing_store.order.model.OrderStatus;
import com.example.mens_clothing_store.order.repository.OrderRepository;
import com.example.mens_clothing_store.order.service.CheckoutService;
import com.example.mens_clothing_store.order.service.OrderExpirationService;
import com.example.mens_clothing_store.payment.dto.PaymentResponse;
import com.example.mens_clothing_store.payment.dto.RefundResponse;
import com.example.mens_clothing_store.payment.gateway.FakePaymentGateway;
import com.example.mens_clothing_store.payment.gateway.GatewayPaymentStatus;
import com.example.mens_clothing_store.payment.model.Payment;
import com.example.mens_clothing_store.payment.model.PaymentStatus;
import com.example.mens_clothing_store.payment.model.RefundStatus;
import com.example.mens_clothing_store.payment.repository.PaymentRepository;
import com.example.mens_clothing_store.payment.repository.RefundRepository;
import com.example.mens_clothing_store.payment.service.PaymentFlowService;
import com.example.mens_clothing_store.payment.service.RefundService;
import com.example.mens_clothing_store.user.model.Users;
import com.example.mens_clothing_store.user.repository.UserRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@SpringBootTest
@ActiveProfiles("test")
@Import(TestContainersConfiguration.class)
class CheckoutPaymentIntegrationTest {

    @Autowired
    private CheckoutService checkoutService;

    @Autowired
    private PaymentFlowService paymentFlowService;

    @Autowired
    private RefundService refundService;

    @Autowired
    private OrderExpirationService orderExpirationService;

    @Autowired
    private ProductAnalyticsService productAnalyticsService;

    @Autowired
    private ProductService productService;

    @Autowired
    private InventoryBalanceService balanceService;

    @Autowired
    private FakePaymentGateway fakePaymentGateway;

    @Autowired
    private OrderRepository orderRepository;

    @Autowired
    private PaymentRepository paymentRepository;

    @Autowired
    private RefundRepository refundRepository;

    @Autowired
    private CartRepository cartRepository;

    @Autowired
    private ProductVariantRepository variantRepository;

    @Autowired
    private InventoryBalanceRepository balanceRepository;

    @Autowired
    private InventoryReservationRepository reservationRepository;

    @Autowired
    private InventoryMovementRepository movementRepository;

    @Autowired
    private CategoryRepository categoryRepository;

    @Autowired
    private ColorRepository colorRepository;

    @Autowired
    private SizeRepository sizeRepository;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Test
    void checkoutPaymentAndFullRefundPersistConsistentState() {
        Scenario scenario = createScenario(5, 2);
        jdbcTemplate.update(
                "UPDATE inventory_balances SET cost_price = ? WHERE variant_id = ?",
                new BigDecimal("80.00"),
                scenario.variantId()
        );

        CheckoutResponse checkout = checkoutService.checkout(
                scenario.userId(),
                OrderTestData.courierRequest(),
                "checkout-" + scenario.suffix()
        );

        Long orderId = checkout.order().id();
        String externalPaymentId = checkout.payment().externalPaymentId();

        assertThat(checkout.order().status()).isEqualTo(OrderStatus.PENDING_PAYMENT);
        assertThat(checkout.order().totalAmount()).isEqualByComparingTo("240.00");
        assertThat(checkout.payment().status()).isEqualTo(PaymentStatus.PENDING);
        assertThat(externalPaymentId).isNotBlank();

        InventoryBalance balance = loadBalance(scenario.variantId());
        assertThat(balance.getStockQuantity()).isEqualTo(5);
        assertThat(balance.getReservedQuantity()).isEqualTo(2);

        InventoryReservation reservation = reservationsFor(orderId).get(0);
        assertThat(reservation.getStatus()).isEqualTo(ReservationStatus.ACTIVE);
        assertThat(cartRepository.findByUserIdWithItems(scenario.userId()).orElseThrow()
                .getItems()).isEmpty();

        fakePaymentGateway.simulateOutcome(
                externalPaymentId,
                GatewayPaymentStatus.SUCCEEDED
        );

        PaymentResponse confirmed = paymentFlowService
                .handleProviderStatusUpdate(externalPaymentId);

        assertThat(confirmed.status()).isEqualTo(PaymentStatus.SUCCEEDED);
        assertThat(orderRepository.findById(orderId).orElseThrow().getStatus())
                .isEqualTo(OrderStatus.PAID);

        balance = loadBalance(scenario.variantId());
        assertThat(balance.getStockQuantity()).isEqualTo(3);
        assertThat(balance.getReservedQuantity()).isZero();
        assertThat(reservationRepository.findById(reservation.getId()).orElseThrow()
                .getStatus()).isEqualTo(ReservationStatus.CONSUMED);

        List<InventoryMovement> saleMovements = movementRepository.findAll().stream()
                .filter(movement -> orderId.equals(movement.getOrderId()))
                .filter(movement -> movement.getMovementType() == InventoryMovementType.SALE)
                .toList();
        assertThat(saleMovements).singleElement().satisfies(movement -> {
            assertThat(movement.getQuantity()).isEqualTo(2);
            assertThat(movement.getSalePrice()).isEqualByComparingTo("120.00");
            assertThat(movement.getCostPrice()).isEqualByComparingTo("80.00");
        });

        TopProductsPageResponse analytics = productAnalyticsService.getTopProducts(
                ProductAnalyticsType.PROFIT,
                0,
                100,
                LocalDate.now().minusDays(1),
                LocalDate.now().plusDays(1)
        );
        assertThat(analytics.content())
                .filteredOn(item -> scenario.productId().equals(item.productId()))
                .singleElement()
                .satisfies(item -> {
                    assertThat(item.soldQuantity()).isEqualTo(2);
                    assertThat(item.revenue()).isEqualByComparingTo("240.00");
                    assertThat(item.profit()).isEqualByComparingTo("80.00");
                });

        String refundKey = "refund-" + scenario.suffix();
        RefundResponse refund = refundService.refundOrder(
                orderId,
                new BigDecimal("240.00"),
                refundKey
        );

        assertThat(refund.status()).isEqualTo(RefundStatus.SUCCEEDED);
        assertThat(refund.externalRefundId()).isNotBlank();

        Payment payment = paymentRepository.findById(checkout.payment().id()).orElseThrow();
        assertThat(payment.getStatus()).isEqualTo(PaymentStatus.REFUNDED);
        assertThat(payment.getRefundedAmount()).isEqualByComparingTo("240.00");
        assertThat(orderRepository.findById(orderId).orElseThrow().getStatus())
                .isEqualTo(OrderStatus.REFUNDED);

        RefundResponse repeated = refundService.refundOrder(
                orderId,
                new BigDecimal("240.00"),
                refundKey
        );

        assertThat(repeated.id()).isEqualTo(refund.id());
        assertThat(repeated.status()).isEqualTo(RefundStatus.SUCCEEDED);
        assertThat(refundRepository.findAllByPaymentIdOrderByIdDesc(payment.getId()))
                .hasSize(1);

        assertThatThrownBy(() -> productService.deleteProductById(scenario.productId()))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void repeatedCheckoutWithSameKeyDoesNotReserveOrChargeTwice() {
        Scenario scenario = createScenario(5, 2);
        String checkoutKey = "checkout-idempotent-" + scenario.suffix();

        CheckoutResponse first = checkoutService.checkout(
                scenario.userId(),
                OrderTestData.courierRequest(),
                checkoutKey
        );
        CheckoutResponse second = checkoutService.checkout(
                scenario.userId(),
                OrderTestData.courierRequest(),
                checkoutKey
        );

        assertThat(second.order().id()).isEqualTo(first.order().id());
        assertThat(second.payment().id()).isEqualTo(first.payment().id());
        assertThat(second.payment().externalPaymentId())
                .isEqualTo(first.payment().externalPaymentId());

        InventoryBalance balance = loadBalance(scenario.variantId());
        assertThat(balance.getStockQuantity()).isEqualTo(5);
        assertThat(balance.getReservedQuantity()).isEqualTo(2);
        assertThat(reservationsFor(first.order().id())).hasSize(1);
    }

    @Test
    void fullRefundOfShippedOrderMarksOrderRefunded() {
        Scenario scenario = createScenario(3, 1);
        CheckoutResponse checkout = checkoutService.checkout(
                scenario.userId(),
                OrderTestData.courierRequest(),
                "checkout-shipped-" + scenario.suffix()
        );

        Long orderId = checkout.order().id();
        String externalPaymentId = checkout.payment().externalPaymentId();

        fakePaymentGateway.simulateOutcome(
                externalPaymentId,
                GatewayPaymentStatus.SUCCEEDED
        );
        paymentFlowService.handleProviderStatusUpdate(externalPaymentId);

        Order order = orderRepository.findById(orderId).orElseThrow();
        order.startProcessing();
        order.markAsShipped();
        orderRepository.saveAndFlush(order);

        RefundResponse refund = refundService.refundOrder(
                orderId,
                checkout.payment().amount(),
                "refund-shipped-" + scenario.suffix()
        );

        assertThat(refund.status()).isEqualTo(RefundStatus.SUCCEEDED);
        assertThat(orderRepository.findById(orderId).orElseThrow().getStatus())
                .isEqualTo(OrderStatus.REFUNDED);
        Payment payment = paymentRepository.findById(checkout.payment().id()).orElseThrow();
        assertThat(payment.getStatus()).isEqualTo(PaymentStatus.REFUNDED);
    }

    @Test
    void expiredOrderCancellationAndLateCaptureRefundsMoneyAndKeepsOrderCancelled() {
        Scenario scenario = createScenario(2, 1);
        CheckoutResponse checkout = checkoutService.checkout(
                scenario.userId(),
                OrderTestData.courierRequest(),
                "checkout-late-" + scenario.suffix()
        );

        Long orderId = checkout.order().id();
        String externalPaymentId = checkout.payment().externalPaymentId();

        boolean expired = orderExpirationService.expireOrder(
                orderId,
                LocalDateTime.now().plusHours(1)
        );

        assertThat(expired).isTrue();
        assertThat(orderRepository.findById(orderId).orElseThrow().getStatus())
                .isEqualTo(OrderStatus.CANCELLED);
        assertThat(paymentRepository.findById(checkout.payment().id()).orElseThrow()
                .getStatus()).isEqualTo(PaymentStatus.CANCELLED);
        assertThat(reservationsFor(orderId))
                .singleElement()
                .extracting(InventoryReservation::getStatus)
                .isEqualTo(ReservationStatus.RELEASED);
        assertThat(loadBalance(scenario.variantId()).getReservedQuantity()).isZero();

        fakePaymentGateway.simulateOutcome(
                externalPaymentId,
                GatewayPaymentStatus.SUCCEEDED
        );

        PaymentResponse result = paymentFlowService
                .handleProviderStatusUpdate(externalPaymentId);

        assertThat(result.status()).isEqualTo(PaymentStatus.REFUNDED);
        assertThat(orderRepository.findById(orderId).orElseThrow().getStatus())
                .isEqualTo(OrderStatus.CANCELLED);
        assertThat(refundRepository.findAllByPaymentIdOrderByIdDesc(checkout.payment().id()))
                .singleElement()
                .extracting(refund -> refund.getStatus())
                .isEqualTo(RefundStatus.SUCCEEDED);

        InventoryBalance balance = loadBalance(scenario.variantId());
        assertThat(balance.getStockQuantity()).isEqualTo(2);
        assertThat(balance.getReservedQuantity()).isZero();
    }

    private InventoryBalance loadBalance(Long variantId) {
        return balanceRepository.findByVariantId(variantId).orElseThrow();
    }

    private List<InventoryReservation> reservationsFor(Long orderId) {
        return reservationRepository.findAllByOrderId(orderId);
    }

    private Scenario createScenario(int stock, int cartQuantity) {
        String suffix = UUID.randomUUID().toString();
        Category category = categoryRepository.save(new Category(
                "Checkout Category " + suffix,
                "checkout-category-" + suffix,
                null,
                new ArrayList<>(),
                true
        ));
        Color color = colorRepository.save(new Color(
                "Checkout Color " + suffix,
                "CC-" + suffix,
                "#000000"
        ));
        Size size = sizeRepository.save(new Size("Checkout Size " + suffix, 1));

        ProductResponse product = productService.createProduct(
                new ProductCreateRequest(
                        "Checkout Product " + suffix,
                        "Test product",
                        category.getId(),
                        new BigDecimal("100.00"),
                        List.of(new ProductColorCreateRequest(
                                color.getId(),
                                List.of(new ProductVariantCreateRequest(
                                        "CHK-SKU-" + suffix,
                                        size.getId(),
                                        new BigDecimal("120.00")
                                )),
                                List.of()
                        )),
                        List.of()
                ),
                List.of()
        );

        Long variantId = product.colors().get(0).sizes().get(0).variantId();
        balanceService.receive(
                variantId,
                new InventoryOperationRequest(stock, "Initial stock")
        );

        Users user = userRepository.save(Users.register(
                "checkout-" + suffix + "@test.local",
                "+79990000000",
                "encoded-password"
        ));

        ProductVariant variant = variantRepository.findById(variantId).orElseThrow();
        Cart cart = new Cart(user);
        cart.addItem(variant, cartQuantity);
        cartRepository.saveAndFlush(cart);

        return new Scenario(product.id(), variantId, user.getId(), suffix);
    }

    private record Scenario(
            Long productId,
            Long variantId,
            Long userId,
            String suffix
    ) {
    }
}
