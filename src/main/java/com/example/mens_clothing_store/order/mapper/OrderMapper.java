package com.example.mens_clothing_store.order.mapper;

import com.example.mens_clothing_store.delivery.model.Delivery;
import com.example.mens_clothing_store.delivery.model.DeliveryMethod;
import com.example.mens_clothing_store.order.dto.DeliveryResponse;
import com.example.mens_clothing_store.order.dto.OrderItemResponse;
import com.example.mens_clothing_store.order.dto.OrderResponse;
import com.example.mens_clothing_store.order.model.Order;
import com.example.mens_clothing_store.order.model.OrderItem;
import org.springframework.stereotype.Component;

import java.util.Arrays;
import java.util.List;
import java.util.stream.Collectors;

@Component
public class OrderMapper {

    public OrderResponse toOrderResponse(Order order) {
        List<OrderItemResponse> items = order.getItems()
                .stream()
                .map(this::toItemResponse)
                .toList();

        Delivery delivery = order.getDelivery();

        return new OrderResponse(
                order.getId(),
                order.getOrderNumber(),
                order.getStatus(),
                items,
                order.getItemsTotal(),
                order.getDeliveryCost(),
                order.getDiscount(),
                order.getTotalAmount(),
                delivery != null
                        ? delivery.getRecipientName()
                        : order.getUser().getEmail(),
                delivery != null
                        ? delivery.getRecipientPhone()
                        : order.getUser().getPhoneNumber(),
                formatAddress(delivery),
                delivery != null ? toDeliveryResponse(delivery) : null,
                order.getPaymentExpiresAt(),
                order.getCreatedAt(),
                order.getUpdatedAt()
        );
    }

    public OrderItemResponse toItemResponse(OrderItem item) {
        return new OrderItemResponse(
                item.getId(),
                item.getVariant().getId(),
                item.getProductName(),
                item.getSku(),
                item.getColorName(),
                item.getSizeName(),
                item.getUnitPrice(),
                item.getQuantity(),
                item.getSubtotal()
        );
    }

    public DeliveryResponse toDeliveryResponse(Delivery delivery) {
        return new DeliveryResponse(
                delivery.getId(),
                delivery.getProvider(),
                delivery.getMethod(),
                delivery.getStatus(),
                delivery.getRecipientName(),
                delivery.getRecipientPhone(),
                delivery.getCountry(),
                delivery.getRegion(),
                delivery.getCity(),
                delivery.getPostalCode(),
                delivery.getStreet(),
                delivery.getHouse(),
                delivery.getApartment(),
                delivery.getPickupPointCode(),
                delivery.getPickupPointName(),
                delivery.getPickupPointAddress(),
                delivery.getDeliveryCost(),
                delivery.getExternalShipmentId(),
                delivery.getTrackingNumber()
        );
    }

    private String formatAddress(Delivery delivery) {
        if (delivery == null) {
            return null;
        }

        if (delivery.getMethod() == DeliveryMethod.PICKUP_POINT) {
            return joinNonBlank(
                    ", ",
                    delivery.getCity(),
                    delivery.getPickupPointAddress()
            );
        }

        return joinNonBlank(
                ", ",
                delivery.getCountry(),
                delivery.getRegion(),
                delivery.getCity(),
                delivery.getStreet(),
                delivery.getHouse(),
                delivery.getApartment()
        );
    }

    private String joinNonBlank(String separator, String... parts) {
        return Arrays.stream(parts)
                .filter(part -> part != null && !part.isBlank())
                .collect(Collectors.joining(separator));
    }
}
