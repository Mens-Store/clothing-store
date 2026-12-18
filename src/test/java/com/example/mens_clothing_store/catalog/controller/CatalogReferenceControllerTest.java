package com.example.mens_clothing_store.catalog.controller;

import com.example.mens_clothing_store.catalog.dto.response.CategoryResponse;
import com.example.mens_clothing_store.catalog.dto.response.ColorResponse;
import com.example.mens_clothing_store.catalog.dto.response.SizeResponse;
import com.example.mens_clothing_store.catalog.service.CategoryService;
import com.example.mens_clothing_store.catalog.service.ColorService;
import com.example.mens_clothing_store.catalog.service.SizeService;
import com.example.mens_clothing_store.common.config.JwtFilter;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.util.List;

import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(controllers = {
        CategoryController.class,
        ColorController.class,
        SizeController.class
})
@AutoConfigureMockMvc(addFilters = false)
class CatalogReferenceControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private CategoryService categoryService;

    @MockitoBean
    private ColorService colorService;

    @MockitoBean
    private SizeService sizeService;

    @MockitoBean
    private JwtFilter jwtFilter;

    @Test
    void getAllCategoriesReturnsReferenceItemsWithIds() throws Exception {
        when(categoryService.getAllCategories()).thenReturn(List.of(
                new CategoryResponse(1L, "Shirts", "shirts", 2L, true)
        ));

        mockMvc.perform(get("/api/admin/categories"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].id").value(1))
                .andExpect(jsonPath("$[0].name").value("Shirts"))
                .andExpect(jsonPath("$[0].slug").value("shirts"))
                .andExpect(jsonPath("$[0].parentId").value(2))
                .andExpect(jsonPath("$[0].active").value(true));
    }

    @Test
    void getAllColorsReturnsReferenceItemsWithIds() throws Exception {
        when(colorService.getAllColors()).thenReturn(List.of(
                new ColorResponse(3L, "Black", "BLACK", "#000000")
        ));

        mockMvc.perform(get("/api/admin/colors"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].id").value(3))
                .andExpect(jsonPath("$[0].name").value("Black"))
                .andExpect(jsonPath("$[0].code").value("BLACK"))
                .andExpect(jsonPath("$[0].hexCode").value("#000000"));
    }

    @Test
    void getAllSizesReturnsReferenceItemsWithIds() throws Exception {
        when(sizeService.getAllSizes()).thenReturn(List.of(
                new SizeResponse(4L, "M", 2)
        ));

        mockMvc.perform(get("/api/admin/sizes"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].id").value(4))
                .andExpect(jsonPath("$[0].name").value("M"))
                .andExpect(jsonPath("$[0].sortOrder").value(2));
    }
}
