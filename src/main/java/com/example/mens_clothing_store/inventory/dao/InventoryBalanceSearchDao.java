package com.example.mens_clothing_store.inventory.dao;

import com.example.mens_clothing_store.catalog.model.*;
import com.example.mens_clothing_store.inventory.model.InventoryBalance;
import jakarta.persistence.EntityManager;
import jakarta.persistence.TypedQuery;
import jakarta.persistence.criteria.*;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Repository;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

@Repository
public class InventoryBalanceSearchDao {

    private final EntityManager em;

    public InventoryBalanceSearchDao(EntityManager em) {
        this.em = em;
    }

    public Page<InventoryBalance> findAllWithFilters(
            Long categoryId,
            Long sizeId,
            String sku,
            Pageable pageable
    ) {
        CriteriaBuilder cb = em.getCriteriaBuilder();

        CriteriaQuery<InventoryBalance> cq =
                cb.createQuery(InventoryBalance.class);

        Root<InventoryBalance> root = cq.from(InventoryBalance.class);

        Join<InventoryBalance, ProductVariant> variant =
                root.join("variant");

        Join<ProductVariant, ProductColor> productColor =
                variant.join("productColor");

        Join<ProductColor, Product> product =
                productColor.join("product");

        Join<Product, Category> category =
                product.join("category");

        Join<ProductVariant, Size> size =
                variant.join("size");

        Fetch<InventoryBalance, ProductVariant> variantFetch =
                root.fetch("variant", JoinType.INNER);

        Fetch<ProductVariant, ProductColor> productColorFetch =
                variantFetch.fetch("productColor", JoinType.INNER);

        Fetch<ProductColor, Product> productFetch =
                productColorFetch.fetch("product", JoinType.INNER);

        productFetch.fetch("category", JoinType.INNER);

        productColorFetch.fetch("color", JoinType.INNER);

        variantFetch.fetch("size", JoinType.INNER);

        List<Predicate> predicates = new ArrayList<>();

        if (categoryId != null) {
            predicates.add(
                    cb.equal(category.get("id"), categoryId)
            );
        }

        if (sizeId != null) {
            predicates.add(
                    cb.equal(size.get("id"), sizeId)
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

        cq.orderBy(
                cb.asc(product.get("name")),
                cb.asc(variant.get("sku"))
        );

        TypedQuery<InventoryBalance> query = em.createQuery(cq);

        query.setFirstResult((int) pageable.getOffset());
        query.setMaxResults(pageable.getPageSize());

        List<InventoryBalance> balances = query.getResultList();

        // Count query
        CriteriaQuery<Long> countQuery =
                cb.createQuery(Long.class);

        Root<InventoryBalance> countRoot =
                countQuery.from(InventoryBalance.class);

        Join<InventoryBalance, ProductVariant> countVariant =
                countRoot.join("variant");

        Join<ProductVariant, ProductColor> countProductColor =
                countVariant.join("productColor");

        Join<ProductColor, Product> countProduct =
                countProductColor.join("product");

        Join<Product, Category> countCategory =
                countProduct.join("category");

        Join<ProductVariant, Size> countSize =
                countVariant.join("size");

        List<Predicate> countPredicates = new ArrayList<>();

        if (categoryId != null) {
            countPredicates.add(
                    cb.equal(countCategory.get("id"), categoryId)
            );
        }

        if (sizeId != null) {
            countPredicates.add(
                    cb.equal(countSize.get("id"), sizeId)
            );
        }

        if (sku != null && !sku.isBlank()) {
            countPredicates.add(
                    cb.like(
                            cb.lower(countVariant.get("sku")),
                            "%" + sku.toLowerCase(Locale.ROOT) + "%"
                    )
            );
        }

        countQuery.select(cb.count(countRoot));
        countQuery.where(
                countPredicates.toArray(new Predicate[0])
        );

        Long totalElements = em.createQuery(countQuery)
                .getSingleResult();

        return new PageImpl<>(
                balances,
                pageable,
                totalElements
        );
    }
}