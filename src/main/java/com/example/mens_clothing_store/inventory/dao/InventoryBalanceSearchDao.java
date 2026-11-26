package com.example.mens_clothing_store.inventory.dao;

import com.example.mens_clothing_store.catalog.model.Category;
import com.example.mens_clothing_store.catalog.model.Product;
import com.example.mens_clothing_store.catalog.model.ProductVariant;
import com.example.mens_clothing_store.catalog.model.Size;
import com.example.mens_clothing_store.inventory.model.InventoryBalance;
import jakarta.persistence.EntityManager;
import jakarta.persistence.criteria.*;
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

    public List<InventoryBalance> findAllWithFilters(
            Long categoryId,
            Long sizeId,
            String sku
    ) {
        CriteriaBuilder cb = em.getCriteriaBuilder();

        CriteriaQuery<InventoryBalance> cq =
                cb.createQuery(InventoryBalance.class);

        Root<InventoryBalance> root = cq.from(InventoryBalance.class);

        Join<InventoryBalance, ProductVariant> variant =
                root.join("variant");

        Join<ProductVariant, Product> product =
                variant.join("product");

        Join<Product, Category> category =
                product.join("category");

        Join<ProductVariant, Size> size =
                variant.join("size");

        Fetch<InventoryBalance, ProductVariant> variantFetch =
                root.fetch("variant", JoinType.INNER);

        Fetch<ProductVariant, Product> productFetch =
                variantFetch.fetch("product", JoinType.INNER);

        productFetch.fetch("category", JoinType.INNER);

        variantFetch.fetch("color", JoinType.INNER);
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

        return em.createQuery(cq).getResultList();
    }
}