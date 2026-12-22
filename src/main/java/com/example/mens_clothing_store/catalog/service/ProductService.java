package com.example.mens_clothing_store.catalog.service;

import com.example.mens_clothing_store.catalog.cache.CatalogChangedEvent;
import com.example.mens_clothing_store.catalog.dto.request.ProductColorCreateRequest;
import com.example.mens_clothing_store.catalog.dto.request.ProductCreateRequest;
import com.example.mens_clothing_store.catalog.dto.request.ProductUpdateRequest;
import com.example.mens_clothing_store.catalog.dto.response.ProductResponse;
import com.example.mens_clothing_store.catalog.dto.response.ProductVariantResponse;
import com.example.mens_clothing_store.catalog.mapper.ProductMapper;
import com.example.mens_clothing_store.catalog.model.*;
import com.example.mens_clothing_store.catalog.repository.CategoryRepository;
import com.example.mens_clothing_store.catalog.repository.ColorRepository;
import com.example.mens_clothing_store.catalog.repository.ProductRepository;
import com.example.mens_clothing_store.common.exception.CategoryNotFoundException;
import com.example.mens_clothing_store.common.exception.ColorNotFoundException;
import com.example.mens_clothing_store.common.exception.ProductNotFoundException;
import com.example.mens_clothing_store.inventory.model.InventoryBalance;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.web.PagedModel;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.time.LocalDateTime;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

@Service
public class ProductService {

    private final ProductRepository productRepository;
    private final CategoryRepository categoryRepository;
    private final ProductVariantService productVariantService;
    private final ProductImageService productImageService;
    private final ProductMapper productMapper;
    private final ColorRepository colorRepository;
    private final ApplicationEventPublisher eventPublisher;

    public ProductService(
            ProductRepository productRepository,
            CategoryRepository categoryRepository,
            ProductVariantService productVariantService,
            ColorRepository colorRepository,
            ProductImageService productImageService,
            ProductMapper productMapper,
            ApplicationEventPublisher eventPublisher
    ) {
        this.productRepository = productRepository;
        this.categoryRepository = categoryRepository;
        this.productVariantService = productVariantService;
        this.productImageService = productImageService;
        this.productMapper = productMapper;
        this.colorRepository = colorRepository;
        this.eventPublisher = eventPublisher;
    }

    @Transactional
    public ProductResponse createProduct(
            ProductCreateRequest request,
            List<MultipartFile> images
    ) {
        Category category = categoryRepository.findById(
                request.categoryId()
        ).orElseThrow(() ->
                new CategoryNotFoundException("Category not found")
        );

        Product product = new Product(
                request.name(),
                request.description(),
                category,
                request.basePrice()
        );

        // Общие фотографии.
        List<MultipartFile> commonImages = selectImages(
                images,
                request.commonImageIndexes()
        );

        productImageService.createImages(
                product,
                null,
                commonImages
        );

        // Проверяем, чтобы один цвет не был добавлен дважды.
        Set<Long> colorIds = new HashSet<>();

        for (ProductColorCreateRequest colorRequest : request.colors()) {

            if (!colorIds.add(colorRequest.colorId())) {
                throw new IllegalArgumentException(
                        "Duplicate color: " + colorRequest.colorId()
                );
            }

            Color color = colorRepository.findById(
                    colorRequest.colorId()
            ).orElseThrow(() ->
                    new ColorNotFoundException("Color not found")
            );

            ProductColor productColor = new ProductColor(
                    product,
                    color
            );

            product.addColor(productColor);

            // Фотографии цвета.
            List<MultipartFile> colorImages = selectImages(
                    images,
                    colorRequest.imageIndexes()
            );

            productImageService.createImages(
                    product,
                    productColor,
                    colorImages
            );

            // Размерные варианты.
            productVariantService.createVariants(
                    productColor,
                    colorRequest.variants()
            );
        }

        Product savedProduct = productRepository.saveAndFlush(product);

        eventPublisher.publishEvent(new CatalogChangedEvent());

        return productMapper.toResponse(savedProduct);
    }

    @Transactional(readOnly = true)
    public PagedModel<ProductResponse> getAllProducts(Pageable pageable) {
        Page<ProductResponse> responsePage = productRepository.findAll(pageable)
                .map(productMapper::toResponse);

        return new PagedModel<>(responsePage);
    }

    @Transactional(readOnly = true)
    public ProductResponse getProductById(Long productId) {
        return productMapper.toResponse(productRepository.findById(productId)
                .orElseThrow(() -> new ProductNotFoundException("Product not found")));
    }

    @Transactional
    public ProductResponse updateProduct(Long productId, ProductUpdateRequest changedProduct) {

        Boolean active = changedProduct.active();

        if (active == null) {
            throw new IllegalArgumentException("Active flag is required");
        }

        Product product = productRepository.findById(productId)
                .orElseThrow(() -> new ProductNotFoundException("Product not found"));

        Category category = categoryRepository.findById(changedProduct.categoryId())
                .orElseThrow(() ->
                        new CategoryNotFoundException("Category not found"));

        product.changeName(changedProduct.name());
        product.changeDescription(changedProduct.description());
        product.changeCategory(category);
        product.changeBasePrice(changedProduct.basePrice());

        if (active) {
            product.activate();
        } else {
            product.deactivate();
        }

        eventPublisher.publishEvent(new CatalogChangedEvent());

        return productMapper.toResponse(product);
    }

    @Transactional
    public void deleteProductById(Long productId) {
        Product product = productRepository.findById(productId)
                .orElseThrow(() ->
                        new ProductNotFoundException("Product not found"));

        productRepository.delete(product);

        eventPublisher.publishEvent(new CatalogChangedEvent());
    }

    private List<MultipartFile> selectImages(
            List<MultipartFile> images,
            List<Integer> indexes
    ) {
        if (indexes == null || indexes.isEmpty()) {
            return List.of();
        }

        if (images == null || images.isEmpty()) {
            throw new IllegalArgumentException(
                    "Image indexes provided, but no images were uploaded"
            );
        }

        return indexes.stream()
                .map(index -> {
                    if (index == null || index < 0 || index >= images.size()) {
                        throw new IllegalArgumentException(
                                "Invalid image index: " + index
                        );
                    }

                    return images.get(index);
                })
                .toList();
    }
}
