package com.example.mens_clothing_store.catalog.service;

import com.example.mens_clothing_store.catalog.dto.request.ProductVariantCreateRequest;
import com.example.mens_clothing_store.catalog.dto.response.ProductVariantResponse;
import com.example.mens_clothing_store.catalog.mapper.ProductMapper;
import com.example.mens_clothing_store.catalog.model.Color;
import com.example.mens_clothing_store.catalog.model.Product;
import com.example.mens_clothing_store.catalog.model.ProductVariant;
import com.example.mens_clothing_store.catalog.model.Size;
import com.example.mens_clothing_store.catalog.repository.ColorRepository;
import com.example.mens_clothing_store.catalog.repository.ProductRepository;
import com.example.mens_clothing_store.catalog.repository.ProductVariantRepository;
import com.example.mens_clothing_store.catalog.repository.SizeRepository;
import com.example.mens_clothing_store.common.exception.ColorNotFoundException;
import com.example.mens_clothing_store.common.exception.DuplicateProductVariantException;
import com.example.mens_clothing_store.common.exception.DuplicateSkuException;
import com.example.mens_clothing_store.common.exception.SizeNotFoundException;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.List;

@Service
@RequiredArgsConstructor
public class ProductVariantService {

    private final ProductVariantRepository productVariantRepository;
    private final ColorRepository colorRepository;
    private final SizeRepository sizeRepository;
    private final ProductRepository productRepository;

    @Transactional
    public void createVariants(
            Product product,
            List<ProductVariantCreateRequest> requests
    ) {
        if (requests == null || requests.isEmpty()) {
            throw new RuntimeException("Request is null");
        }

        List<ProductVariant> variants = new ArrayList<>();

        for (ProductVariantCreateRequest request : requests) {

            if (productVariantRepository.existsBySku(request.sku())) {
                throw new DuplicateSkuException(
                        "SKU already exists: " + request.sku()
                );
            }

            if (productVariantRepository
                    .existsByProductIdAndColorIdAndSizeId(
                            product.getId(),
                            request.colorId(),
                            request.sizeId()
                    )) {
                throw new DuplicateProductVariantException(
                        "This product variant already exists"
                );
            }

            Color color = colorRepository.findById(request.colorId())
                    .orElseThrow(() ->
                            new ColorNotFoundException("Color not found")
                    );

            Size size = sizeRepository.findById(request.sizeId())
                    .orElseThrow(() ->
                            new SizeNotFoundException("Size not found")
                    );

            ProductVariant variant = new ProductVariant();

            product.addVariant(variant);

            variant.setSku(request.sku());
            variant.setColor(color);
            variant.setSize(size);

            variant.setPrice(
                    request.price() != null
                            ? request.price()
                            : product.getBasePrice()
            );

            variants.add(variant);
        }

    }


}
