package com.slicko.catalog;

import com.slicko.catalog.entity.Category;
import com.slicko.catalog.entity.Product;
import com.slicko.catalog.entity.ProductImage;
import com.slicko.catalog.entity.ProductVariant;
import com.slicko.catalog.enums.ProductStatus;
import com.slicko.catalog.repository.CategoryRepository;
import com.slicko.catalog.repository.ProductImageRepository;
import com.slicko.catalog.repository.ProductRepository;
import com.slicko.catalog.repository.ProductVariantRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.resttestclient.TestRestTemplate;
import org.springframework.boot.resttestclient.autoconfigure.AutoConfigureTestRestTemplate;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.http.ResponseEntity;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

@Testcontainers
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@AutoConfigureTestRestTemplate
class ProductBrowseDetailIntegrationTest {

    @Container
    @ServiceConnection
    static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:16-alpine");

    @DynamicPropertySource
    static void props(DynamicPropertyRegistry r) {
        r.add("eureka.client.enabled", () -> "false");
        r.add("spring.kafka.listener.auto-startup", () -> "false");
    }

    @Autowired
    private CategoryRepository categoryRepository;
    @Autowired
    private ProductRepository productRepository;
    @Autowired
    private ProductVariantRepository variantRepository;
    @Autowired
    private ProductImageRepository imageRepository;

    @Autowired
    private TestRestTemplate rest;

    private UUID productPublicId;

    @BeforeEach
    void seed() {
        Category category = new Category();
        category.setName("Apparel");
        category.setSlug("apparel-" + UUID.randomUUID());
        category = categoryRepository.save(category);

        Product product = new Product();
        product.setSellerId(UUID.randomUUID());
        product.setCategory(category);
        product.setName("Handwoven Cotton Saree");
        product.setSlug("handwoven-cotton-saree-" + UUID.randomUUID());
        product.setStatus(ProductStatus.ACTIVE);
        product.setCurrency("INR");
        product.setReturnable(true);
        product = productRepository.save(product);

        ProductVariant variant = new ProductVariant();
        variant.setProduct(product);
        variant.setSku("PRIYA-SAREE-INDIGO-" + UUID.randomUUID().toString().substring(0,8).toUpperCase());
        variant.setVariantName("Indigo / Free Size");
        variant.setPricePaise(249900L);
        variant.setMrpPaise(299900L);
        variant.setCurrency("INR");
        variant.setStatus("ACTIVE");
        variant.setDefaultVariant(true);
        variantRepository.save(variant);

        ProductImage image = new ProductImage();
        image.setProduct(product);
        image.setObjectKey("products/saree-1.jpg");
        image.setSortOrder(0);
        image.setPrimaryImage(true);
        image.setContentType("image/jpeg");
        image.setSizeBytes(1000L);
        imageRepository.save(image);

        productPublicId = product.getPublicId();
    }

    @Test
    void browseReturnsSeededProduct() {
        ResponseEntity<String> response = rest.getForEntity("/api/v1/products", String.class);
        assertThat(response.getStatusCode().is2xxSuccessful()).isTrue();
        assertThat(response.getBody()).contains("Handwoven Cotton Saree");
    }

    @Test
    void productDetailReturnsVariantsAndImages() {
        ResponseEntity<String> response = rest.getForEntity("/api/v1/products/" + productPublicId, String.class);
        assertThat(response.getStatusCode().is2xxSuccessful()).isTrue();
        assertThat(response.getBody()).contains("Indigo / Free Size");
        assertThat(response.getBody()).contains("products/saree-1.jpg");
    }
}
