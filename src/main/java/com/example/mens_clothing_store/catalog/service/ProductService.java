package com.example.mens_clothing_store.catalog.service;

import com.example.mens_clothing_store.catalog.dto.request.ProductCreateRequest;
import com.example.mens_clothing_store.catalog.dto.request.ProductUpdateRequest;
import com.example.mens_clothing_store.catalog.dto.response.ProductResponse;
import com.example.mens_clothing_store.catalog.dto.response.ProductVariantResponse;
import com.example.mens_clothing_store.catalog.mapper.ProductMapper;
import com.example.mens_clothing_store.catalog.model.Category;
import com.example.mens_clothing_store.catalog.model.Product;
import com.example.mens_clothing_store.catalog.model.ProductVariant;
import com.example.mens_clothing_store.catalog.repository.CategoryRepository;
import com.example.mens_clothing_store.catalog.repository.ProductRepository;
import com.example.mens_clothing_store.common.exception.CategoryNotFoundException;
import com.example.mens_clothing_store.common.exception.ProductNotFoundException;
import com.example.mens_clothing_store.inventory.model.InventoryBalance;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PagedModel;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.time.LocalDateTime;
import java.util.List;

@Service
public class ProductService {

    private final ProductRepository productRepository;
    private final CategoryRepository categoryRepository;
    private final ProductVariantService productVariantService;
    private final ProductImageService productImageService;
    private final ProductMapper productMapper;

    public ProductService(
            ProductRepository productRepository,
            CategoryRepository categoryRepository,
            ProductVariantService productVariantService,
            ProductImageService productImageService,
            ProductMapper productMapper
    ) {
        this.productRepository = productRepository;
        this.categoryRepository = categoryRepository;
        this.productVariantService = productVariantService;
        this.productImageService = productImageService;
        this.productMapper = productMapper;
    }

    @Transactional
    public ProductResponse createProduct(
            ProductCreateRequest request,
            List<MultipartFile> images
    ) {
        Category category = categoryRepository.findById(request.categoryId())
                .orElseThrow(() ->
                        new CategoryNotFoundException("Category not found"));

        Product product = new Product(
                request.name(),
                request.description(),
                category,
                request.basePrice()
        );

        product = productRepository.save(product);

        productVariantService.createVariants(
                product,
                request.variants()
        );

        productImageService.createImages(
                product,
                images
        );

        return productMapper.toResponse(product);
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

        Product product = productRepository.findById(productId)
                .orElseThrow(() -> new ProductNotFoundException("Product not found"));

        Category category = categoryRepository.findById(changedProduct.categoryId())
                .orElseThrow(() ->
                        new CategoryNotFoundException("Category not found"));

        product.changeName(changedProduct.name());
        product.changeDescription(changedProduct.description());
        product.changeCategory(category);
        product.changeBasePrice(changedProduct.basePrice());

        return productMapper.toResponse(product);
    }

    @Transactional
    public void deleteProductById(Long productId) {
        Product product = productRepository.findById(productId)
                .orElseThrow(() ->
                        new ProductNotFoundException("Product not found"));

        productRepository.delete(product);
    }
}
