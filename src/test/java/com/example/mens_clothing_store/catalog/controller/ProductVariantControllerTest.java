package com.example.mens_clothing_store.catalog.controller;

import com.example.mens_clothing_store.catalog.dto.request.ProductVariantUpdateRequest;
import com.example.mens_clothing_store.catalog.dto.response.ProductVariantResponse;
import com.example.mens_clothing_store.catalog.service.ProductVariantService;
import com.example.mens_clothing_store.common.config.JwtFilter;
import com.example.mens_clothing_store.common.exception.ProductVariantNotFoundException;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.math.BigDecimal;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(controllers = ProductVariantController.class)
@AutoConfigureMockMvc(addFilters = false)
class ProductVariantControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private ProductVariantService productVariantService;

    @MockitoBean
    private JwtFilter jwtFilter;

    @Test
    void updateVariantReturnsStructuredNotFoundWhenVariantDoesNotExist() throws Exception {
        when(productVariantService.updateVariant(
                eq(999L),
                any(ProductVariantUpdateRequest.class)
        )).thenThrow(new ProductVariantNotFoundException("Variant not found"));

        mockMvc.perform(put("/api/admin/product-colors/1/variants/999")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "sku": "SHIRT-BLACK-M",
                                  "price": 120.00
                                }
                                """))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value(404))
                .andExpect(jsonPath("$.message").value("Variant not found"))
                .andExpect(jsonPath("$.path")
                        .value("/api/admin/product-colors/1/variants/999"));
    }

    @Test
    void updateVariantReturnsUpdatedVariant() throws Exception {
        when(productVariantService.updateVariant(
                eq(7L),
                eq(new ProductVariantUpdateRequest("SHIRT-BLACK-M", new BigDecimal("120.00")))
        )).thenReturn(new ProductVariantResponse(
                7L,
                "SHIRT-BLACK-M",
                "M",
                new BigDecimal("120.00"),
                5,
                true
        ));

        mockMvc.perform(put("/api/admin/product-colors/1/variants/7")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "sku": "SHIRT-BLACK-M",
                                  "price": 120.00
                                }
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(7))
                .andExpect(jsonPath("$.sku").value("SHIRT-BLACK-M"))
                .andExpect(jsonPath("$.price").value(120.00))
                .andExpect(jsonPath("$.active").value(true));
    }
}
