-- V1__create_initial_schema.sql
-- StockLock Initial Database Schema: Users, Products, and Inventory

CREATE TABLE app_users (
    id UUID PRIMARY KEY,
    email VARCHAR(254) NOT NULL UNIQUE,
    password_hash VARCHAR(255) NOT NULL,
    full_name VARCHAR(120) NOT NULL,
    role VARCHAR(20) NOT NULL,
    enabled BOOLEAN NOT NULL DEFAULT TRUE,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL,
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL,
    CONSTRAINT chk_app_users_role CHECK (role IN ('CUSTOMER', 'SELLER', 'ADMIN'))
);

CREATE INDEX idx_app_users_email ON app_users (email);

CREATE TABLE products (
    id UUID PRIMARY KEY,
    seller_id UUID NOT NULL,
    sku VARCHAR(64) NOT NULL,
    name VARCHAR(150) NOT NULL,
    description VARCHAR(2000),
    category VARCHAR(80) NOT NULL,
    price NUMERIC(12, 2) NOT NULL,
    image_url VARCHAR(2048),
    active BOOLEAN NOT NULL DEFAULT TRUE,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL,
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL,
    CONSTRAINT fk_products_seller FOREIGN KEY (seller_id) REFERENCES app_users (id) ON DELETE RESTRICT,
    CONSTRAINT uk_products_seller_sku UNIQUE (seller_id, sku),
    CONSTRAINT chk_products_price CHECK (price >= 0)
);

CREATE INDEX idx_products_seller_id ON products (seller_id);
CREATE INDEX idx_products_category_active ON products (category, active);

CREATE TABLE inventory (
    product_id UUID PRIMARY KEY,
    on_hand_quantity INTEGER NOT NULL DEFAULT 0,
    reserved_quantity INTEGER NOT NULL DEFAULT 0,
    inventory_version BIGINT NOT NULL DEFAULT 0,
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL,
    CONSTRAINT fk_inventory_product FOREIGN KEY (product_id) REFERENCES products (id) ON DELETE RESTRICT,
    CONSTRAINT chk_inventory_on_hand CHECK (on_hand_quantity >= 0),
    CONSTRAINT chk_inventory_reserved CHECK (reserved_quantity >= 0),
    CONSTRAINT chk_inventory_reserved_lte_on_hand CHECK (reserved_quantity <= on_hand_quantity)
);
