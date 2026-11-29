package com.shopverse.productservice.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.Objects;

/**
 * Product entity representing items in the ShopVerse catalogue.
 */
@Entity
@Table(name = "products")
public class Product extends BaseEntity {

    @Column(name = "name", nullable = false, length = 150)
    private String name;

    @Column(name = "description", length = 2000)
    private String description;

    @Column(name = "sku", nullable = false, unique = true, length = 100)
    private String sku;

    @Column(name = "price", nullable = false, precision = 12, scale = 2)
    private BigDecimal price;

    @Column(name = "stock_quantity", nullable = false)
    private Integer stockQuantity;

    @Column(name = "category", nullable = false, length = 100)
    private String category;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 20)
    private ProductStatus status;

    @Column(name = "modified_by", nullable = false, length = 100)
    private String modifiedBy;

    @Column(name = "image_url", length = 500)
    private String imageUrl;

    protected Product() {
        super();
    }

    public Product(Long id, String name, String description, String sku, BigDecimal price,
                   Integer stockQuantity, String category, ProductStatus status,
                   String modifiedBy, LocalDateTime createdAt, LocalDateTime updatedAt) {
        this(id, name, description, sku, price, stockQuantity, category, status, null, modifiedBy, createdAt, updatedAt);
    }

    public Product(Long id, String name, String description, String sku, BigDecimal price,
                   Integer stockQuantity, String category, ProductStatus status, String imageUrl,
                   String modifiedBy, LocalDateTime createdAt, LocalDateTime updatedAt) {
        super(id, createdAt, updatedAt);
        this.name = name;
        this.description = description;
        this.sku = sku;
        this.price = price;
        this.stockQuantity = stockQuantity != null ? stockQuantity : 0;
        this.category = category;
        this.status = status != null ? status : ProductStatus.ACTIVE;
        this.imageUrl = imageUrl;
        this.modifiedBy = modifiedBy != null ? modifiedBy : "SYSTEM";
    }

    public static Product createNew(String name, String description, String sku, BigDecimal price,
                                    Integer stockQuantity, String category, String modifiedBy) {
        return createNew(name, description, sku, price, stockQuantity, category, null, modifiedBy);
    }

    public static Product createNew(String name, String description, String sku, BigDecimal price,
                                    Integer stockQuantity, String category, String imageUrl, String modifiedBy) {
        LocalDateTime now = LocalDateTime.now();
        return new Product(null, name, description, sku, price, stockQuantity, category,
                ProductStatus.ACTIVE, imageUrl, modifiedBy != null ? modifiedBy : "SYSTEM", now, now);
    }

    public String getImageUrl() {
        return imageUrl;
    }

    public void setImageUrl(String imageUrl) {
        this.imageUrl = imageUrl;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public String getDescription() {
        return description;
    }

    public void setDescription(String description) {
        this.description = description;
    }

    public String getSku() {
        return sku;
    }

    public void setSku(String sku) {
        this.sku = sku;
    }

    public BigDecimal getPrice() {
        return price;
    }

    public void setPrice(BigDecimal price) {
        this.price = price;
    }

    public Integer getStockQuantity() {
        return stockQuantity;
    }

    public void setStockQuantity(Integer stockQuantity) {
        this.stockQuantity = stockQuantity;
    }

    public String getCategory() {
        return category;
    }

    public void setCategory(String category) {
        this.category = category;
    }

    public ProductStatus getStatus() {
        return status;
    }

    public void setStatus(ProductStatus status) {
        this.status = status;
    }

    public String getModifiedBy() {
        return modifiedBy;
    }

    public void setModifiedBy(String modifiedBy) {
        this.modifiedBy = modifiedBy;
    }

    @PrePersist
    protected void onProductCreate() {
        if (this.status == null) {
            this.status = ProductStatus.ACTIVE;
        }
        if (this.stockQuantity == null) {
            this.stockQuantity = 0;
        }
        if (this.modifiedBy == null) {
            this.modifiedBy = "SYSTEM";
        }
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (o == null || getClass() != o.getClass()) return false;
        Product product = (Product) o;
        return Objects.equals(getId(), product.getId()) && Objects.equals(sku, product.sku);
    }

    @Override
    public int hashCode() {
        return Objects.hash(getId(), sku);
    }

    @Override
    public String toString() {
        return "Product{" +
                "id=" + getId() +
                ", name='" + name + '\'' +
                ", sku='" + sku + '\'' +
                ", price=" + price +
                ", stockQuantity=" + stockQuantity +
                ", category='" + category + '\'' +
                ", status=" + status +
                ", modifiedBy='" + modifiedBy + '\'' +
                '}';
    }
}

