ALTER TABLE users ADD name VARCHAR(255) NULL;
ALTER TABLE users ADD phone VARCHAR(20) NULL;
ALTER TABLE users ADD modified_by VARCHAR(100) NULL;

UPDATE users SET name = full_name WHERE name IS NULL;
UPDATE users SET phone = phone_number WHERE phone IS NULL;
UPDATE users SET modified_by = 'system' WHERE modified_by IS NULL;

ALTER TABLE users ALTER COLUMN name VARCHAR(255) NOT NULL;
ALTER TABLE users ALTER COLUMN modified_by VARCHAR(100) NOT NULL;

ALTER TABLE users DROP COLUMN password_hash;
ALTER TABLE users DROP COLUMN full_name;
ALTER TABLE users DROP COLUMN phone_number;

ALTER TABLE users ALTER COLUMN created_at DATETIME NOT NULL;
ALTER TABLE users ALTER COLUMN updated_at DATETIME NOT NULL;
