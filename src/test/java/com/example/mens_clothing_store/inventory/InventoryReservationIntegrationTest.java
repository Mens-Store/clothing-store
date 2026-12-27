package com.example.mens_clothing_store.inventory;

import com.example.mens_clothing_store.catalog.dto.request.ProductColorCreateRequest;
import com.example.mens_clothing_store.catalog.dto.request.ProductCreateRequest;
import com.example.mens_clothing_store.catalog.dto.request.ProductVariantCreateRequest;
import com.example.mens_clothing_store.catalog.dto.response.ProductResponse;
import com.example.mens_clothing_store.catalog.model.Category;
import com.example.mens_clothing_store.catalog.model.Color;
import com.example.mens_clothing_store.catalog.model.Size;
import com.example.mens_clothing_store.catalog.repository.CategoryRepository;
import com.example.mens_clothing_store.catalog.repository.ColorRepository;
import com.example.mens_clothing_store.catalog.repository.SizeRepository;
import com.example.mens_clothing_store.catalog.service.ProductService;
import com.example.mens_clothing_store.common.exception.InsufficientStockException;
import com.example.mens_clothing_store.common.exception.InventoryConflictException;
import com.example.mens_clothing_store.config.TestContainersConfiguration;
import com.example.mens_clothing_store.inventory.dto.request.ConsumeReservationRequest;
import com.example.mens_clothing_store.inventory.dto.request.CreateReservationRequest;
import com.example.mens_clothing_store.inventory.dto.request.InventoryOperationRequest;
import com.example.mens_clothing_store.inventory.dto.response.InventoryReservationResponse;
import com.example.mens_clothing_store.inventory.model.InventoryBalance;
import com.example.mens_clothing_store.inventory.model.InventoryMovement;
import com.example.mens_clothing_store.inventory.model.InventoryMovementType;
import com.example.mens_clothing_store.inventory.model.InventoryReservation;
import com.example.mens_clothing_store.inventory.model.ReservationStatus;
import com.example.mens_clothing_store.inventory.repository.InventoryBalanceRepository;
import com.example.mens_clothing_store.inventory.repository.InventoryMovementRepository;
import com.example.mens_clothing_store.inventory.repository.InventoryReservationRepository;
import com.example.mens_clothing_store.inventory.service.InventoryBalanceService;
import com.example.mens_clothing_store.inventory.service.InventoryReservationService;
import com.example.mens_clothing_store.order.model.Order;
import com.example.mens_clothing_store.order.model.OrderStatus;
import com.example.mens_clothing_store.order.repository.OrderRepository;
import com.example.mens_clothing_store.order.service.OrderExpirationService;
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
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@SpringBootTest
@ActiveProfiles("test")
@Import(TestContainersConfiguration.class)
class InventoryReservationIntegrationTest {

    @Autowired
    private InventoryReservationService reservationService;

    @Autowired
    private InventoryBalanceService balanceService;

    @Autowired
    private OrderExpirationService orderExpirationService;

    @Autowired
    private ProductService productService;

    @Autowired
    private CategoryRepository categoryRepository;

    @Autowired
    private ColorRepository colorRepository;

    @Autowired
    private SizeRepository sizeRepository;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private OrderRepository orderRepository;

    @Autowired
    private InventoryBalanceRepository balanceRepository;

    @Autowired
    private InventoryReservationRepository reservationRepository;

    @Autowired
    private InventoryMovementRepository movementRepository;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Test
    void reserveThenConsumeDecrementsStockAndCreatesSaleMovement() {
        VariantFixture variant = createVariantWithStock(5);
        Order order = createOrder();

        InventoryReservationResponse reservation = reservationService
                .createReservation(new CreateReservationRequest(
                        variant.variantId(),
                        order.getId(),
                        2,
                        LocalDateTime.now().plusMinutes(10)
                ));

        assertThat(reservation.status()).isEqualTo(ReservationStatus.ACTIVE);
        InventoryBalance balance = loadBalance(variant.variantId());
        assertThat(balance.getStockQuantity()).isEqualTo(5);
        assertThat(balance.getReservedQuantity()).isEqualTo(2);
        assertThat(balance.getAvailableQuantity()).isEqualTo(3);

        reservationService.consumeReservation(
                reservation.id(),
                new ConsumeReservationRequest(null)
        );

        balance = loadBalance(variant.variantId());
        assertThat(balance.getStockQuantity()).isEqualTo(3);
        assertThat(balance.getReservedQuantity()).isZero();
        assertThat(reservationRepository.findById(reservation.id()).orElseThrow()
                .getStatus()).isEqualTo(ReservationStatus.CONSUMED);

        List<InventoryMovement> movements = movementRepository.findAll().stream()
                .filter(movement -> order.getId().equals(movement.getOrderId()))
                .filter(movement -> movement.getMovementType() == InventoryMovementType.SALE)
                .toList();

        assertThat(movements).singleElement().satisfies(movement -> {
            assertThat(movement.getVariant().getId()).isEqualTo(variant.variantId());
            assertThat(movement.getQuantity()).isEqualTo(2);
            assertThat(movement.getSalePrice()).isEqualByComparingTo("120.00");
            assertThat(movement.getCostPrice()).isNull();
        });
    }

    @Test
    void releaseIsIdempotentAndReturnsReservedStockOnce() {
        VariantFixture variant = createVariantWithStock(5);
        Order order = createOrder();

        InventoryReservationResponse reservation = reservationService
                .createReservation(new CreateReservationRequest(
                        variant.variantId(),
                        order.getId(),
                        3,
                        LocalDateTime.now().plusMinutes(10)
                ));

        assertThat(loadBalance(variant.variantId()).getReservedQuantity()).isEqualTo(3);

        reservationService.releaseReservation(reservation.id());
        reservationService.releaseReservation(reservation.id());

        InventoryBalance balance = loadBalance(variant.variantId());
        assertThat(balance.getStockQuantity()).isEqualTo(5);
        assertThat(balance.getReservedQuantity()).isZero();
        assertThat(reservationRepository.findById(reservation.id()).orElseThrow()
                .getStatus()).isEqualTo(ReservationStatus.RELEASED);
    }

    @Test
    void expireReturnsStockAndExpiredReservationCannotBeConsumedOrReleasedAgain() {
        VariantFixture variant = createVariantWithStock(4);
        Order order = createOrder();

        InventoryReservationResponse reservation = reservationService
                .createReservation(new CreateReservationRequest(
                        variant.variantId(),
                        order.getId(),
                        2,
                        LocalDateTime.now().plusMinutes(10)
                ));

        expireReservationDirectly(reservation.id());

        reservationService.expireExpiredReservations();

        InventoryBalance balance = loadBalance(variant.variantId());
        assertThat(balance.getStockQuantity()).isEqualTo(4);
        assertThat(balance.getReservedQuantity()).isZero();
        assertThat(reservationRepository.findById(reservation.id()).orElseThrow()
                .getStatus()).isEqualTo(ReservationStatus.EXPIRED);

        reservationService.releaseReservation(reservation.id());

        assertThat(loadBalance(variant.variantId()).getReservedQuantity()).isZero();
        assertThatThrownBy(() -> reservationService.consumeReservation(
                reservation.id(),
                new ConsumeReservationRequest(null)
        ))
                .isInstanceOf(InventoryConflictException.class)
                .hasMessage("Reservation is not active");
    }

    @Test
    void orderExpirationSucceedsAfterReservationWasAlreadyExpired() {
        VariantFixture variant = createVariantWithStock(3);
        Order order = createOrder();

        InventoryReservationResponse reservation = reservationService
                .createReservation(new CreateReservationRequest(
                        variant.variantId(),
                        order.getId(),
                        2,
                        LocalDateTime.now().plusMinutes(10)
                ));

        expireReservationDirectly(reservation.id());
        reservationService.expireExpiredReservations();

        boolean expired = orderExpirationService.expireOrder(
                order.getId(),
                LocalDateTime.now().plusHours(1)
        );

        assertThat(expired).isTrue();
        assertThat(orderRepository.findById(order.getId()).orElseThrow()
                .getStatus()).isEqualTo(OrderStatus.CANCELLED);
        assertThat(reservationRepository.findById(reservation.id()).orElseThrow()
                .getStatus()).isEqualTo(ReservationStatus.EXPIRED);
        assertThat(loadBalance(variant.variantId()).getReservedQuantity()).isZero();
    }

    @Test
    void concurrentReservationsCannotOversellLastUnits() throws Exception {
        VariantFixture variant = createVariantWithStock(5);
        Order firstOrder = createOrder();
        Order secondOrder = createOrder();

        CountDownLatch ready = new CountDownLatch(2);
        CountDownLatch start = new CountDownLatch(1);
        ExecutorService executor = Executors.newFixedThreadPool(2);

        try {
            List<Future<Boolean>> futures = new ArrayList<>();
            for (Order order : List.of(firstOrder, secondOrder)) {
                futures.add(executor.submit(() -> {
                    ready.countDown();
                    start.await(10, TimeUnit.SECONDS);

                    try {
                        reservationService.createReservation(new CreateReservationRequest(
                                variant.variantId(),
                                order.getId(),
                                3,
                                LocalDateTime.now().plusMinutes(10)
                        ));
                        return true;
                    } catch (InsufficientStockException ex) {
                        return false;
                    }
                }));
            }

            assertThat(ready.await(10, TimeUnit.SECONDS)).isTrue();
            start.countDown();

            long successes = 0;
            for (Future<Boolean> future : futures) {
                if (future.get(30, TimeUnit.SECONDS)) {
                    successes++;
                }
            }

            assertThat(successes).isEqualTo(1);
        } finally {
            executor.shutdownNow();
        }

        InventoryBalance balance = loadBalance(variant.variantId());
        assertThat(balance.getStockQuantity()).isEqualTo(5);
        assertThat(balance.getReservedQuantity()).isEqualTo(3);
        assertThat(balance.getAvailableQuantity()).isEqualTo(2);
        assertThat(reservationRepository.findAll().stream()
                .filter(reservation -> reservation.getOrderId().equals(firstOrder.getId())
                        || reservation.getOrderId().equals(secondOrder.getId()))
                .count()).isEqualTo(1);
    }

    @Test
    void databaseConstraintsRejectNegativeStockAndDanglingOrderReferences() {
        VariantFixture variant = createVariantWithStock(1);

        assertThatThrownBy(() -> jdbcTemplate.update(
                "UPDATE inventory_balances SET stock_quantity = -1 WHERE variant_id = ?",
                variant.variantId()
        )).isInstanceOf(DataIntegrityViolationException.class);

        assertThatThrownBy(() -> jdbcTemplate.update(
                """
                        INSERT INTO inventory_reservations
                            (variant_id, order_id, quantity, status, expires_at, created_at)
                        VALUES (?, ?, ?, ?, ?, ?)
                        """,
                variant.variantId(),
                -999_999L,
                1,
                "ACTIVE",
                LocalDateTime.now().plusMinutes(5),
                LocalDateTime.now()
        )).isInstanceOf(DataIntegrityViolationException.class);

        assertThat(loadBalance(variant.variantId()).getStockQuantity()).isEqualTo(1);
    }

    private void expireReservationDirectly(Long reservationId) {
        jdbcTemplate.update(
                "UPDATE inventory_reservations SET expires_at = ? WHERE id = ?",
                LocalDateTime.now().minusMinutes(1),
                reservationId
        );
    }

    private InventoryBalance loadBalance(Long variantId) {
        return balanceRepository.findByVariantId(variantId).orElseThrow();
    }

    private VariantFixture createVariantWithStock(int stock) {
        String suffix = UUID.randomUUID().toString();
        Category category = categoryRepository.save(new Category(
                "Inventory Category " + suffix,
                "inventory-category-" + suffix,
                null,
                new ArrayList<>(),
                true
        ));
        Color color = colorRepository.save(new Color(
                "Inventory Color " + suffix,
                "IC-" + suffix,
                "#000000"
        ));
        Size size = sizeRepository.save(new Size("Inventory Size " + suffix, 1));

        ProductResponse product = productService.createProduct(
                new ProductCreateRequest(
                        "Inventory Product " + suffix,
                        "Test product",
                        category.getId(),
                        new BigDecimal("100.00"),
                        List.of(new ProductColorCreateRequest(
                                color.getId(),
                                List.of(new ProductVariantCreateRequest(
                                        "INV-SKU-" + suffix,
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

        if (stock > 0) {
            balanceService.receive(
                    variantId,
                    new InventoryOperationRequest(stock, "Initial stock")
            );
        }

        return new VariantFixture(product.id(), variantId);
    }

    private Order createOrder() {
        String suffix = UUID.randomUUID().toString();
        Users user = userRepository.save(Users.register(
                "inventory-" + suffix + "@test.local",
                "+79990000000",
                "encoded-password"
        ));
        Order order = new Order(
                user,
                "INV-" + suffix,
                LocalDateTime.now().plusMinutes(30),
                null
        );
        return orderRepository.saveAndFlush(order);
    }

    private record VariantFixture(Long productId, Long variantId) {
    }
}
