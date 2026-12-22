package com.example.mens_clothing_store.catalog.service;

import com.example.mens_clothing_store.catalog.cache.CategoryChangedEvent;
import com.example.mens_clothing_store.catalog.dto.request.CategoryCreateRequest;
import com.example.mens_clothing_store.catalog.dto.response.CategoryCreateResponse;
import com.example.mens_clothing_store.catalog.dto.response.CategoryResponse;
import com.example.mens_clothing_store.catalog.dto.response.ColorResponse;
import com.example.mens_clothing_store.catalog.dto.response.SizeResponse;
import com.example.mens_clothing_store.catalog.model.Category;
import com.example.mens_clothing_store.catalog.model.Color;
import com.example.mens_clothing_store.catalog.model.Size;
import com.example.mens_clothing_store.catalog.repository.CategoryRepository;
import com.example.mens_clothing_store.catalog.repository.ColorRepository;
import com.example.mens_clothing_store.catalog.repository.SizeRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.Sort;

import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class CatalogReferenceServiceTest {

    @Mock
    private CategoryRepository categoryRepository;

    @Mock
    private ColorRepository colorRepository;

    @Mock
    private SizeRepository sizeRepository;

    @Mock
    private ApplicationEventPublisher eventPublisher;

    @Test
    void getAllCategoriesMapsIdParentAndActivityAndSortsByName() {
        Category parent = new Category(
                "Men",
                "men",
                null,
                new ArrayList<>(),
                true
        );
        parent.setId(5L);

        Category child = new Category(
                "Shirts",
                "shirts",
                parent,
                new ArrayList<>(),
                false
        );
        child.setId(7L);

        when(categoryRepository.findAll(any(Sort.class)))
                .thenReturn(List.of(child));

        CategoryService service = new CategoryService(categoryRepository, eventPublisher);

        List<CategoryResponse> result = service.getAllCategories();

        assertThat(result).containsExactly(
                new CategoryResponse(7L, "Shirts", "shirts", 5L, false)
        );

        ArgumentCaptor<Sort> sortCaptor = ArgumentCaptor.forClass(Sort.class);
        verify(categoryRepository).findAll(sortCaptor.capture());
        assertThat(sortCaptor.getValue().getOrderFor("name"))
                .isNotNull()
                .satisfies(order -> assertThat(order.getDirection())
                        .isEqualTo(Sort.Direction.ASC));
    }

    @Test
    void getAllColorsMapsAllColorFieldsAndSortsByName() {
        Color color = new Color("Black", "BLACK", "#000000");
        color.setId(3L);
        when(colorRepository.findAll(any(Sort.class))).thenReturn(List.of(color));

        ColorService service = new ColorService(colorRepository);

        List<ColorResponse> result = service.getAllColors();

        assertThat(result).containsExactly(
                new ColorResponse(3L, "Black", "BLACK", "#000000")
        );

        ArgumentCaptor<Sort> sortCaptor = ArgumentCaptor.forClass(Sort.class);
        verify(colorRepository).findAll(sortCaptor.capture());
        assertThat(sortCaptor.getValue().getOrderFor("name"))
                .isNotNull()
                .satisfies(order -> assertThat(order.getDirection())
                        .isEqualTo(Sort.Direction.ASC));
    }

    @Test
    void getAllSizesMapsIdNameAndSortOrderInRepositoryOrder() {
        Size small = new Size("S", 1);
        small.setId(1L);
        Size medium = new Size("M", 2);
        medium.setId(2L);
        when(sizeRepository.findAllByOrderBySortOrderAsc())
                .thenReturn(List.of(small, medium));

        SizeService service = new SizeService(sizeRepository);

        List<SizeResponse> result = service.getAllSizes();

        assertThat(result).containsExactly(
                new SizeResponse(1L, "S", 1),
                new SizeResponse(2L, "M", 2)
        );
        verify(sizeRepository).findAllByOrderBySortOrderAsc();
    }

    @Test
    void createCategoryPublishesCategoryChangedEvent() {
        when(categoryRepository.save(any(Category.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        CategoryService service = new CategoryService(categoryRepository, eventPublisher);

        CategoryCreateResponse result = service.createCategory(
                new CategoryCreateRequest("Shirts", "shirts", null)
        );

        assertThat(result).isEqualTo(
                new CategoryCreateResponse("Shirts", "shirts", null)
        );
        verify(categoryRepository).save(any(Category.class));
        verify(eventPublisher).publishEvent(any(CategoryChangedEvent.class));
    }
}
