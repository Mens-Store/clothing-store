package com.example.mens_clothing_store.inventory.service;

import com.example.mens_clothing_store.catalog.model.ProductVariant;
import com.example.mens_clothing_store.common.exception.InventoryConflictException;
import com.example.mens_clothing_store.inventory.mapper.InventoryMapper;
import com.example.mens_clothing_store.inventory.model.InventoryBalance;
import com.example.mens_clothing_store.inventory.model.InventoryReservation;
import com.example.mens_clothing_store.inventory.model.ReservationStatus;
import com.example.mens_clothing_store.inventory.repository.InventoryBalanceRepository;
import com.example.mens_clothing_store.inventory.repository.InventoryMovementRepository;
import com.example.mens_clothing_store.inventory.repository.InventoryReservationRepository;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import static com.example.mens_clothing_store.cart.CartTestData.variant;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class InventoryReservationServiceTest {

    @Mock
    private InventoryBalanceRepository balanceRepository;

    @Mock
    private InventoryReservationRepository reservationRepository;

    @Mock
    private InventoryMapper inventoryMapper;

    @Mock
    private InventoryMovementRepository movementRepository;

    @Mock
    private EntityManager entityManager;

    private InventoryReservationService service;

    @BeforeEach
    void setUp() {
        service = new InventoryReservationService(
                balanceRepository,
                reservationRepository,
                inventoryMapper,
                movementRepository,
                entityManager
        );
    }

    @Test
    void releaseOfAlreadyReleasedReservationIsNoOp() {
        ProductVariant variant = variant(100L, 5L, 7L, "1000.00", 5);
        InventoryBalance balance = variant.getInventoryBalance();
        balance.reserve(2);

        InventoryReservation reservation = new InventoryReservation(
                variant,
                42L,
                2,
                LocalDateTime.now().plusMinutes(10)
        );
        reservation.release();

        when(reservationRepository.findByIdForUpdate(1L))
                .thenReturn(Optional.of(reservation));

        service.releaseReservation(1L);

        assertThat(reservation.getStatus()).isEqualTo(ReservationStatus.RELEASED);
        assertThat(balance.getReservedQuantity()).isEqualTo(2);
        verify(balanceRepository, never()).findByVariantIdForUpdate(any());
    }

    @Test
    void releaseOfExpiredReservationIsNoOp() {
        ProductVariant variant = variant(100L, 5L, 7L, "1000.00", 5);
        InventoryBalance balance = variant.getInventoryBalance();
        balance.reserve(2);

        LocalDateTime now = LocalDateTime.now();
        InventoryReservation reservation = new InventoryReservation(
                variant,
                42L,
                2,
                now.plusMinutes(10)
        );
        reservation.expire(now.plusMinutes(11));

        when(reservationRepository.findByIdForUpdate(1L))
                .thenReturn(Optional.of(reservation));

        service.releaseReservation(1L);

        assertThat(reservation.getStatus()).isEqualTo(ReservationStatus.EXPIRED);
        assertThat(balance.getReservedQuantity()).isEqualTo(2);
        verify(balanceRepository, never()).findByVariantIdForUpdate(any());
    }

    @Test
    void releaseOfActiveReservationReturnsStock() {
        ProductVariant variant = variant(100L, 5L, 7L, "1000.00", 5);
        InventoryBalance balance = variant.getInventoryBalance();
        balance.reserve(2);

        InventoryReservation reservation = new InventoryReservation(
                variant,
                42L,
                2,
                LocalDateTime.now().plusMinutes(10)
        );

        when(reservationRepository.findByIdForUpdate(1L))
                .thenReturn(Optional.of(reservation));
        when(balanceRepository.findByVariantIdForUpdate(100L))
                .thenReturn(Optional.of(balance));

        service.releaseReservation(1L);

        assertThat(reservation.getStatus()).isEqualTo(ReservationStatus.RELEASED);
        assertThat(balance.getReservedQuantity()).isZero();
        assertThat(balance.getAvailableQuantity()).isEqualTo(5);
        verify(entityManager).refresh(balance, LockModeType.PESSIMISTIC_WRITE);
    }

    @Test
    void consumeOfNonActiveReservationThrowsConflict() {
        ProductVariant variant = variant(100L, 5L, 7L, "1000.00", 5);
        InventoryReservation reservation = new InventoryReservation(
                variant,
                42L,
                1,
                LocalDateTime.now().plusMinutes(10)
        );
        reservation.release();

        assertThatThrownBy(() -> reservation.consume(LocalDateTime.now()))
                .isInstanceOf(InventoryConflictException.class)
                .hasMessage("Reservation is not active");
    }

    @Test
    void consumeOfExpiredReservationThrowsConflict() {
        ProductVariant variant = variant(100L, 5L, 7L, "1000.00", 5);
        LocalDateTime now = LocalDateTime.now();
        InventoryReservation reservation = new InventoryReservation(
                variant,
                42L,
                1,
                now.plusMinutes(10)
        );

        assertThatThrownBy(() -> reservation.consume(now.plusMinutes(11)))
                .isInstanceOf(InventoryConflictException.class)
                .hasMessage("Reservation has expired");
    }

    @Test
    void expireSkipsReservationsThatAreNoLongerActive() {
        ProductVariant variant = variant(100L, 5L, 7L, "1000.00", 5);
        InventoryBalance balance = variant.getInventoryBalance();
        balance.reserve(1);

        InventoryReservation reservation = new InventoryReservation(
                variant,
                42L,
                1,
                LocalDateTime.now().plusMinutes(10)
        );
        reservation.release();

        when(reservationRepository.findExpiredReservationIds(
                eq(ReservationStatus.ACTIVE),
                any(LocalDateTime.class)
        )).thenReturn(List.of(1L));
        when(reservationRepository.findByIdForUpdate(1L))
                .thenReturn(Optional.of(reservation));

        service.expireExpiredReservations();

        assertThat(reservation.getStatus()).isEqualTo(ReservationStatus.RELEASED);
        assertThat(balance.getReservedQuantity()).isEqualTo(1);
        verify(balanceRepository, never()).findByVariantIdForUpdate(any());
    }
}
