package com.example.mens_clothing_store.payment.dto;

import jakarta.validation.constraints.NotNull;

public record SimulatePaymentRequest(

        @NotNull
        FakePaymentOutcome outcome

) {}
