ALTER TABLE users ADD password_hash VARCHAR(255) NULL;
UPDATE users SET password_hash = '$2a$12$eACCYoNOHEqgkZddBx2guOGW3PnOBgtG3DwUzwhie3GQ27.AYXOeG' WHERE password_hash IS NULL;
ALTER TABLE users ALTER COLUMN password_hash VARCHAR(255) NOT NULL;
