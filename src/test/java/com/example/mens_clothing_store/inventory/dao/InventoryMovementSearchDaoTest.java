package com.example.mens_clothing_store.inventory.dao;

import com.example.mens_clothing_store.catalog.model.Color;
import com.example.mens_clothing_store.catalog.model.Product;
import com.example.mens_clothing_store.catalog.model.ProductColor;
import com.example.mens_clothing_store.catalog.model.ProductVariant;
import com.example.mens_clothing_store.inventory.model.InventoryMovement;
import jakarta.persistence.EntityManager;
import jakarta.persistence.TypedQuery;
import jakarta.persistence.criteria.CriteriaBuilder;
import jakarta.persistence.criteria.CriteriaQuery;
import jakarta.persistence.criteria.Fetch;
import jakarta.persistence.criteria.Join;
import jakarta.persistence.criteria.JoinType;
import jakarta.persistence.criteria.Order;
import jakarta.persistence.criteria.Path;
import jakarta.persistence.criteria.Root;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class InventoryMovementSearchDaoTest {

    @Mock
    private EntityManager em;

    @Mock
    private CriteriaBuilder cb;

    @Mock
    private CriteriaQuery<InventoryMovement> cq;

    @Mock
    private Root<InventoryMovement> root;

    @Mock
    private Join<InventoryMovement, ProductVariant> variantJoin;

    @Mock
    private Fetch<InventoryMovement, ProductVariant> variantFetch;

    @Mock
    private Fetch<ProductVariant, ProductColor> productColorFetch;

    @Mock
    private Fetch<ProductColor, Product> productFetch;

    @Mock
    private Fetch<ProductColor, Color> colorFetch;

    @Mock
    private Path<Object> createdAtPath;

    @Mock
    private Order createdAtOrder;

    @Mock
    private TypedQuery<InventoryMovement> typedQuery;

    @Test
    @SuppressWarnings("unchecked")
    void findAllWithFiltersFetchesMovementGraphThroughProductColor() {
        when(em.getCriteriaBuilder()).thenReturn(cb);
        when(cb.createQuery(InventoryMovement.class)).thenReturn(cq);
        when(cq.from(InventoryMovement.class)).thenReturn(root);
        doReturn(variantJoin)
                .when(root)
                .join("variant", JoinType.INNER);
        doReturn(variantFetch)
                .when(root)
                .fetch("variant", JoinType.INNER);
        doReturn(productColorFetch)
                .when(variantFetch)
                .fetch("productColor", JoinType.INNER);
        doReturn(productFetch)
                .when(productColorFetch)
                .fetch("product", JoinType.INNER);
        doReturn(colorFetch)
                .when(productColorFetch)
                .fetch("color", JoinType.INNER);
        when(root.get("createdAt")).thenReturn(createdAtPath);
        when(cb.desc(createdAtPath)).thenReturn(createdAtOrder);
        when(em.createQuery(cq)).thenReturn(typedQuery);
        when(typedQuery.getResultList()).thenReturn(List.of());

        InventoryMovementSearchDao dao = new InventoryMovementSearchDao(em);

        List<InventoryMovement> result = dao.findAllWithFilters(
                null,
                null,
                null,
                null,
                null
        );

        assertThat(result).isEmpty();
        verify(root).join("variant", JoinType.INNER);
        verify(root).fetch("variant", JoinType.INNER);
        verify(variantFetch).fetch("productColor", JoinType.INNER);
        verify(productColorFetch).fetch("product", JoinType.INNER);
        verify(productColorFetch).fetch("color", JoinType.INNER);
        verify(cq).orderBy(createdAtOrder);
    }
}
