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
import com.example.mens_clothing_store.common.exception.*;
import com.example.mens_clothing_store.inventory.model.InventoryBalance;
import com.example.mens_clothing_store.inventory.repository.InventoryBalanceRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PagedModel;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.List;

@Service
public class ProductVariantService {

    private final ProductVariantRepository productVariantRepository;
    private final ColorRepository colorRepository;
    private final SizeRepository sizeRepository;
    private final ProductRepository productRepository;
    private final InventoryBalanceRepository inventoryBalanceRepository;

    private final ProductMapper productMapper;

    public ProductVariantService(
            ProductVariantRepository productVariantRepository,
            ColorRepository colorRepository,
            SizeRepository sizeRepository,
            ProductRepository productRepository,
            InventoryBalanceRepository inventoryBalanceRepository,
            ProductMapper productMapper
    ) {
        this.productVariantRepository = productVariantRepository;
        this.colorRepository = colorRepository;
        this.sizeRepository = sizeRepository;
        this.productRepository = productRepository;
        this.inventoryBalanceRepository = inventoryBalanceRepository;
        this.productMapper = productMapper;
    }

    @Transactional
    public void createVariants(
            Product product,
            List<ProductVariantCreateRequest> requests
    ) {
        if (requests == null || requests.isEmpty()) {
            throw new IllegalArgumentException("Variants list cannot be empty");
        }

        List<ProductVariant> variants = new ArrayList<>();

        for (ProductVariantCreateRequest request : requests) {

            if (productVariantRepository.existsBySku(request.sku())) {
                throw new DuplicateSkuException(
                        "SKU already exists: " + request.sku()
                );
            }

            if (productVariantRepository.existsByProductIdAndColorIdAndSizeId(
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

        List<ProductVariant> savedVariants =
                productVariantRepository.saveAll(variants);

        List<InventoryBalance> balances = savedVariants.stream()
                .map(variant -> {
                    InventoryBalance balance = new InventoryBalance();

                    balance.setVariant(variant);
                    balance.setStockQuantity(0);
                    balance.setReservedQuantity(0);
                    balance.setLowStockThreshold(3);

                    variant.setInventoryBalance(balance);

                    return balance;
                })
                .toList();

        // 3. Сохраняем балансы
        inventoryBalanceRepository.saveAll(balances);
    }

    @Transactional
    public ProductVariantResponse createVariant(Long productId, ProductVariantCreateRequest request) {

        Product product = productRepository.findById(productId)
                .orElseThrow(() -> new ProductNotFoundException("Product not found"));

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

        ProductVariant savedVariant =
                productVariantRepository.save(variant);

        InventoryBalance balance = new InventoryBalance();

        balance.setVariant(savedVariant);
        balance.setStockQuantity(0);
        balance.setReservedQuantity(0);
        balance.setLowStockThreshold(3);

        inventoryBalanceRepository.save(balance);

        return new ProductVariantResponse(
                variant.getId(),
                variant.getSku(),
                variant.getColor().getName(),
                variant.getSize().getName(),
                variant.getPrice(),
                variant.getInventoryBalance().getStockQuantity()
        );
    }

    @Transactional(readOnly = true)
    public PagedModel<ProductVariantResponse> getAllVariants(Pageable pageable) {
        Page<ProductVariantResponse> responsePage = productVariantRepository.findAll(pageable)
                .map(productMapper::toProductVariantResponse);

        return new PagedModel<>(responsePage);
    }

    @Transactional(readOnly = true)
    public ProductVariantResponse getVariantById(Long variantId) {
        return productMapper.toProductVariantResponse(productVariantRepository.findById(variantId).
                orElseThrow(() -> new ProductVariantNotFound("Variant not found")));
    }

    @Transactional
    public ProductVariantResponse updateVariant(Long variantId, ProductVariantCreateRequest changedVariant) {
        ProductVariant productVariant = productVariantRepository.findById(variantId)
                .orElseThrow(() -> new ProductVariantNotFound("Variant not found"));

        Color color = colorRepository.findById(changedVariant.colorId())
                .orElseThrow(() ->
                        new ColorNotFoundException("Color not found")
                );

        Size size = sizeRepository.findById(changedVariant.sizeId())
                .orElseThrow(() ->
                        new SizeNotFoundException("Size not found")
                );

        productVariant.setSku(changedVariant.sku());
        productVariant.setColor(color);
        productVariant.setSize(size);
        productVariant.setPrice(changedVariant.price());

        ProductVariant savedVariant = productVariantRepository.save(productVariant);

        return productMapper.toProductVariantResponse(savedVariant);
    }

    @Transactional
    public void deleteVariantById(Long variantId) {
        ProductVariant variant = productVariantRepository.findById(variantId)
                .orElseThrow(() ->
                        new ProductVariantNotFound("Variant not found"));
    }
}
