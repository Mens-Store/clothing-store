package com.example.mens_clothing_store.inventory.dao;

import com.example.mens_clothing_store.catalog.model.ProductColor;
import com.example.mens_clothing_store.catalog.model.ProductVariant;
import com.example.mens_clothing_store.inventory.model.InventoryMovement;
import com.example.mens_clothing_store.inventory.model.InventoryMovementType;
import jakarta.persistence.EntityManager;
import jakarta.persistence.criteria.*;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Repository;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

@Repository
public class InventoryMovementSearchDao {

    private final EntityManager em;

    public InventoryMovementSearchDao(EntityManager em) {
        this.em = em;
    }

    public List<InventoryMovement> findAllWithFilters(
            Long variantId,
            InventoryMovementType movementType,
            LocalDateTime from,
            LocalDateTime to,
            String sku
    ) {
        CriteriaBuilder cb = em.getCriteriaBuilder();

        CriteriaQuery<InventoryMovement> cq =
                cb.createQuery(InventoryMovement.class);

        Root<InventoryMovement> root =
                cq.from(InventoryMovement.class);

        Join<InventoryMovement, ProductVariant> variant =
                root.join("variant", JoinType.INNER);

        Fetch<InventoryMovement, ProductVariant> variantFetch =
                root.fetch("variant", JoinType.INNER);

        Fetch<ProductVariant, ProductColor> productColorFetch =
                variantFetch.fetch("productColor", JoinType.INNER);

        productColorFetch.fetch("product", JoinType.INNER);
        productColorFetch.fetch("color", JoinType.INNER);

        List<Predicate> predicates = new ArrayList<>();

        if (variantId != null) {
            predicates.add(
                    cb.equal(variant.get("id"), variantId)
            );
        }

        if (movementType != null) {
            predicates.add(
                    cb.equal(root.get("movementType"), movementType)
            );
        }

        if (from != null) {
            predicates.add(
                    cb.greaterThanOrEqualTo(root.get("createdAt"), from)
            );
        }

        if (to != null) {
            predicates.add(
                    cb.lessThanOrEqualTo(root.get("createdAt"), to)
            );
        }

        if (sku != null && !sku.isBlank()) {
            predicates.add(
                    cb.like(
                            cb.lower(variant.get("sku")),
                            "%" + sku.toLowerCase(Locale.ROOT) + "%"
                    )
            );
        }

        cq.select(root);

        cq.where(predicates.toArray(new Predicate[0]));

        cq.orderBy(cb.desc(root.get("createdAt")));

        return em.createQuery(cq).getResultList();
    }
}