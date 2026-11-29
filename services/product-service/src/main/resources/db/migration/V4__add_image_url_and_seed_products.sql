-- ============================================================================
-- Flyway Migration V4: Add image_url to Products and Seed Demo Catalogue
-- Target: Microsoft SQL Server 2019+
-- Service: PRODUCT-SERVICE
-- ============================================================================

IF COL_LENGTH(N'dbo.products', N'image_url') IS NULL
BEGIN
    ALTER TABLE dbo.products ADD image_url VARCHAR(500) NULL;
END;
GO

-- Seed rich demo catalogue if empty
IF NOT EXISTS (SELECT 1 FROM dbo.products)
BEGIN
    INSERT INTO dbo.products (name, description, sku, price, stock_quantity, category, status, image_url, modified_by, created_at, updated_at)
    VALUES
    (N'Apple iPhone 15 Pro', N'Latest titanium design with A17 Pro chip, 48MP camera system, and USB-C.', N'IPHONE-15-PRO', 999.00, 25, N'Smartphones', N'ACTIVE', N'https://images.unsplash.com/photo-1695048133142-1a20484d2569?auto=format&fit=crop&w=600&q=80', N'SEED_DATA', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP),
    (N'Samsung Galaxy S24 Ultra', N'Galaxy AI, 200MP camera, built-in S Pen, and titanium frame.', N'GALAXY-S24-ULTRA', 1199.00, 15, N'Smartphones', N'ACTIVE', N'https://images.unsplash.com/photo-1610945415295-d9bbf067e59c?auto=format&fit=crop&w=600&q=80', N'SEED_DATA', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP),
    (N'MacBook Pro 16-inch M3', N'Supercharged by M3 Pro with 18-core GPU, Liquid Retina XDR display, 36GB memory.', N'MACBOOK-PRO-16-M3', 2499.00, 10, N'Laptops', N'ACTIVE', N'https://images.unsplash.com/photo-1517336714731-489689fd1ca8?auto=format&fit=crop&w=600&q=80', N'SEED_DATA', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP),
    (N'Dell XPS 15 Laptop', N'15.6-inch OLED 3.5K display, Intel Core i7-13700H, 32GB RAM, 1TB SSD.', N'DELL-XPS-15', 1699.00, 18, N'Laptops', N'ACTIVE', N'https://images.unsplash.com/photo-1593642632823-8f785ba67e45?auto=format&fit=crop&w=600&q=80', N'SEED_DATA', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP),
    (N'Sony WH-1000XM5 Wireless Headphones', N'Industry-leading noise cancellation, 30-hour battery life, ultra-comfortable lightweight design.', N'SONY-WH1000XM5', 399.00, 30, N'Audio', N'ACTIVE', N'https://images.unsplash.com/photo-1505740420928-5e560c06d30e?auto=format&fit=crop&w=600&q=80', N'SEED_DATA', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP),
    (N'Apple Watch Ultra 2', N'Rugged titanium case, precision dual-frequency GPS, up to 36 hours of battery life.', N'WATCH-ULTRA-2', 799.00, 12, N'Wearables', N'ACTIVE', N'https://images.unsplash.com/photo-1523275335684-37898b6baf30?auto=format&fit=crop&w=600&q=80', N'SEED_DATA', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP),
    (N'LG UltraFine 27-inch 4K Monitor', N'27-inch 4K UHD IPS display, HDR400, USB Type-C 90W power delivery.', N'LG-27-4K-MONITOR', 549.00, 8, N'Displays', N'ACTIVE', N'https://images.unsplash.com/photo-1527443224154-c4a3942d3acf?auto=format&fit=crop&w=600&q=80', N'SEED_DATA', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP),
    (N'Keychron Q1 Pro Mechanical Keyboard', N'Full aluminum wireless custom mechanical keyboard, hot-swappable switches, RGB backlight.', N'KEYCHRON-Q1-PRO', 199.00, 22, N'Accessories', N'ACTIVE', N'https://images.unsplash.com/photo-1587829741301-dc798b83add3?auto=format&fit=crop&w=600&q=80', N'SEED_DATA', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP),
    (N'Logitech MX Master 3S Wireless Mouse', N'Quiet clicks, 8K DPI any-surface tracking, MagSpeed electromagnetic scrolling.', N'LOGI-MX-MASTER-3S', 99.00, 40, N'Accessories', N'ACTIVE', N'https://images.unsplash.com/photo-1615663245857-ac93bb7c39e7?auto=format&fit=crop&w=600&q=80', N'SEED_DATA', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP),
    (N'Anker 737 Power Bank (24,000mAh)', N'140W fast portable charger with smart digital display, multi-device fast charging.', N'ANKER-737-PB', 149.00, 0, N'Accessories', N'ACTIVE', N'https://images.unsplash.com/photo-1609592426868-68f76d9154b7?auto=format&fit=crop&w=600&q=80', N'SEED_DATA', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP);
END;
