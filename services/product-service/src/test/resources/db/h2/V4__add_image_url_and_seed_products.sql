-- ============================================================================
-- Flyway Migration V4: Add image_url to Products and Seed Demo Catalogue (H2)
-- Target: H2 Database (MSSQL Compatibility Mode) for Offline Deterministic Tests
-- Service: PRODUCT-SERVICE
-- ============================================================================

ALTER TABLE products ADD COLUMN image_url VARCHAR(500);
