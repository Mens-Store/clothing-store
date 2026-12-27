package com.example.mens_clothing_store.common.exception;

import com.example.mens_clothing_store.common.config.JwtFilter;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(controllers = GlobalExceptionHandlerTest.ProbeController.class)
@AutoConfigureMockMvc(addFilters = false)
@TestPropertySource(properties = "app.storage.upload-dir=target/test-uploads")
@Import(GlobalExceptionHandlerTest.ProbeController.class)
class GlobalExceptionHandlerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private JwtFilter jwtFilter;

    @Test
    void missingUploadedFileReturnsNotFound() throws Exception {
        mockMvc.perform(get("/uploads/missing-file.png"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value(404))
                .andExpect(jsonPath("$.message").value("Resource not found"))
                .andExpect(jsonPath("$.path").value("/uploads/missing-file.png"));
    }

    @Test
    void unmappedPublicRouteReturnsNotFound() throws Exception {
        mockMvc.perform(get("/api/catalog/missing-product"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value(404));
    }

    @Test
    void unexpectedExceptionStillReturnsInternalServerError() throws Exception {
        mockMvc.perform(get("/probe/failure"))
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.status").value(500))
                .andExpect(jsonPath("$.message").value("Internal server error"));
    }

    @Test
    void invalidRequestParameterTypeReturnsStructuredBadRequest() throws Exception {
        mockMvc.perform(get("/probe/type").param("count", "abc"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.error").value("Bad Request"))
                .andExpect(jsonPath("$.message").value("Invalid value for parameter 'count'"))
                .andExpect(jsonPath("$.path").value("/probe/type"));
    }

    @Test
    void missingRequiredRequestParameterReturnsStructuredBadRequest() throws Exception {
        mockMvc.perform(get("/probe/required"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.message").value("Required request parameter 'filter' is missing"))
                .andExpect(jsonPath("$.path").value("/probe/required"));
    }

    @Test
    void variantNotFoundExceptionReturnsStructuredNotFound() throws Exception {
        mockMvc.perform(get("/probe/variant-missing"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value(404))
                .andExpect(jsonPath("$.message").value("Variant not found"))
                .andExpect(jsonPath("$.path").value("/probe/variant-missing"));
    }

    @Test
    void duplicateEmailExceptionReturnsStructuredConflict() throws Exception {
        mockMvc.perform(get("/probe/email-conflict"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.status").value(409))
                .andExpect(jsonPath("$.message").value("Email already exists"))
                .andExpect(jsonPath("$.path").value("/probe/email-conflict"));
    }

    @Test
    void inventoryConflictReturnsStructuredConflict() throws Exception {
        mockMvc.perform(get("/probe/inventory-conflict"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.status").value(409))
                .andExpect(jsonPath("$.message").value("Reservation is not active"))
                .andExpect(jsonPath("$.path").value("/probe/inventory-conflict"));
    }

    @Test
    void dataIntegrityViolationReturnsStructuredConflictWithoutLeakingCause() throws Exception {
        mockMvc.perform(get("/probe/data-integrity"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.status").value(409))
                .andExpect(jsonPath("$.message").value("Request conflicts with existing data"))
                .andExpect(jsonPath("$.path").value("/probe/data-integrity"));
    }

    @RestController
    static class ProbeController {

        @GetMapping("/probe/failure")
        String failure() {
            throw new IllegalStateException("unexpected failure");
        }

        @GetMapping("/probe/type")
        String type(@RequestParam Integer count) {
            return count.toString();
        }

        @GetMapping("/probe/required")
        String required(@RequestParam String filter) {
            return filter;
        }

        @GetMapping("/probe/variant-missing")
        String variantMissing() {
            throw new ProductVariantNotFoundException("Variant not found");
        }

        @GetMapping("/probe/email-conflict")
        String emailConflict() {
            throw new EmailAlreadyExistsException("Email already exists");
        }

        @GetMapping("/probe/inventory-conflict")
        String inventoryConflict() {
            throw new InventoryConflictException("Reservation is not active");
        }

        @GetMapping("/probe/data-integrity")
        String dataIntegrity() {
            throw new org.springframework.dao.DataIntegrityViolationException(
                    "could not execute statement; duplicate key value violates unique constraint"
            );
        }
    }
}
