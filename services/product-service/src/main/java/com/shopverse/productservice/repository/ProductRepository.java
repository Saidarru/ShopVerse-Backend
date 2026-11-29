package com.shopverse.productservice.repository;

import com.shopverse.productservice.entity.Product;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.Optional;

@Repository
public interface ProductRepository extends JpaRepository<Product, Long>, JpaSpecificationExecutor<Product> {

    Optional<Product> findBySku(String sku);

    boolean existsBySku(String sku);

    boolean existsBySkuAndIdNot(String sku, Long id);

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("UPDATE Product p SET p.stockQuantity = p.stockQuantity - :quantity, p.updatedAt = CURRENT_TIMESTAMP " +
            "WHERE p.id = :productId AND p.status = com.shopverse.productservice.entity.ProductStatus.ACTIVE " +
            "AND p.stockQuantity >= :quantity")
    int decrementStockIfAvailable(@Param("productId") Long productId, @Param("quantity") Integer quantity);

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("UPDATE Product p SET p.stockQuantity = p.stockQuantity + :quantity, p.updatedAt = CURRENT_TIMESTAMP " +
            "WHERE p.id = :productId")
    int incrementStock(@Param("productId") Long productId, @Param("quantity") Integer quantity);

    long countByStatus(com.shopverse.productservice.entity.ProductStatus status);

    @Query("SELECT COUNT(p) FROM Product p WHERE p.stockQuantity <= 0")
    long countOutOfStockProducts();

    @Query("SELECT COUNT(p) FROM Product p WHERE p.stockQuantity > 0 AND p.stockQuantity <= :threshold")
    long countLowStockProducts(@Param("threshold") int threshold);

    @Query("SELECT COALESCE(SUM(p.stockQuantity), 0) FROM Product p")
    long sumStockQuantity();

    @Query("SELECT COUNT(DISTINCT p.category) FROM Product p WHERE p.category IS NOT NULL")
    long countDistinctCategories();

    @Query("SELECT new com.shopverse.productservice.dto.AdminCategorySummaryResponse(" +
            "p.category, COUNT(p), " +
            "SUM(CASE WHEN p.status = com.shopverse.productservice.entity.ProductStatus.ACTIVE THEN 1L ELSE 0L END), " +
            "SUM(CASE WHEN p.stockQuantity <= 0 THEN 1L ELSE 0L END)) " +
            "FROM Product p WHERE p.category IS NOT NULL GROUP BY p.category ORDER BY p.category ASC")
    java.util.List<com.shopverse.productservice.dto.AdminCategorySummaryResponse> findCategorySummaries();

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("UPDATE Product p SET p.stockQuantity = p.stockQuantity + :delta, p.modifiedBy = :actor, p.updatedAt = :updatedAt WHERE p.id = :id AND p.stockQuantity + :delta >= 0")
    int adjustStockAtomically(
            @Param("id") Long id,
            @Param("delta") Integer delta,
            @Param("actor") String actor,
            @Param("updatedAt") java.time.LocalDateTime updatedAt
    );
}
