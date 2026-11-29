package com.shopverse.productservice.repository;

import com.shopverse.productservice.entity.Product;
import com.shopverse.productservice.entity.ProductStatus;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.test.context.ActiveProfiles;

import java.math.BigDecimal;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@DataJpaTest
@ActiveProfiles("test")
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
class ProductRepositoryTest {

    @Autowired
    private ProductRepository productRepository;

    private Product createProduct(String sku, String category, ProductStatus status, BigDecimal price) {
        Product p = Product.createNew("Item " + sku, "Desc", sku, price, 10, category, "SYSTEM");
        p.setStatus(status);
        return productRepository.save(p);
    }

    @Test
    @DisplayName("Repository: Persists product and retrieves by generated primary key ID")
    void saveAndFindById_Success() {
        Product p = createProduct("PROD-001", "Hardware", ProductStatus.ACTIVE, new BigDecimal("49.99"));

        Optional<Product> found = productRepository.findById(p.getId());

        assertThat(found).isPresent();
        assertThat(found.get().getSku()).isEqualTo("PROD-001");
        assertThat(found.get().getCategory()).isEqualTo("Hardware");
        assertThat(found.get().getPrice()).isEqualTo(new BigDecimal("49.99"));
        assertThat(found.get().getCreatedAt()).isNotNull();
        assertThat(found.get().getUpdatedAt()).isNotNull();
    }

    @Test
    @DisplayName("Repository: Finds product by unique SKU")
    void findBySku_Success() {
        createProduct("SKU-TEST-123", "Apparel", ProductStatus.ACTIVE, new BigDecimal("25.00"));

        Optional<Product> found = productRepository.findBySku("SKU-TEST-123");

        assertThat(found).isPresent();
        assertThat(found.get().getCategory()).isEqualTo("Apparel");
    }

    @Test
    @DisplayName("Repository: existsBySku returns true when SKU exists and false otherwise")
    void existsBySku_ReturnsCorrectBoolean() {
        createProduct("EXISTING-SKU", "Books", ProductStatus.ACTIVE, new BigDecimal("15.50"));

        assertThat(productRepository.existsBySku("EXISTING-SKU")).isTrue();
        assertThat(productRepository.existsBySku("NON-EXISTENT-SKU")).isFalse();
    }

    @Test
    @DisplayName("Repository: existsBySkuAndIdNot returns true only when SKU belongs to different product")
    void existsBySkuAndIdNot_VerifiesDuplicateExcludingSelf() {
        Product p1 = createProduct("SKU-AAA", "Books", ProductStatus.ACTIVE, new BigDecimal("10.00"));
        Product p2 = createProduct("SKU-BBB", "Books", ProductStatus.ACTIVE, new BigDecimal("20.00"));

        assertThat(productRepository.existsBySkuAndIdNot("SKU-AAA", p1.getId())).isFalse();
        assertThat(productRepository.existsBySkuAndIdNot("SKU-AAA", p2.getId())).isTrue();
    }

    @Test
    @DisplayName("Repository: Database rejects duplicate SKU violating unique constraint")
    void duplicateSku_ThrowsException() {
        createProduct("UNIQUE-SKU-99", "Tools", ProductStatus.ACTIVE, new BigDecimal("30.00"));

        Product duplicate = Product.createNew("Another Item", null, "UNIQUE-SKU-99",
                new BigDecimal("40.00"), 5, "Tools", "SYSTEM");

        assertThatThrownBy(() -> {
            productRepository.saveAndFlush(duplicate);
        }).isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    @DisplayName("Repository: Specification filtering by category and status")
    void specificationFiltering_ByCategoryAndStatus() {
        createProduct("SKU-CAT-1", "Phones", ProductStatus.ACTIVE, new BigDecimal("500.00"));
        createProduct("SKU-CAT-2", "Phones", ProductStatus.INACTIVE, new BigDecimal("400.00"));
        createProduct("SKU-CAT-3", "Laptops", ProductStatus.ACTIVE, new BigDecimal("1200.00"));

        Specification<Product> categorySpec = (root, query, cb) -> cb.equal(root.get("category"), "Phones");
        Specification<Product> statusSpec = (root, query, cb) -> cb.equal(root.get("status"), ProductStatus.ACTIVE);
        Specification<Product> spec = categorySpec.and(statusSpec);

        Page<Product> page = productRepository.findAll(spec, PageRequest.of(0, 10, Sort.by("id")));

        assertThat(page.getTotalElements()).isEqualTo(1);
        assertThat(page.getContent().get(0).getSku()).isEqualTo("SKU-CAT-1");
    }
}
