-- V3__create_flash_sale_schema.sql
-- StockLock Flash Sale Engine Schema: Campaigns, Customer Counters, and Reservations

-- 1. Flash Sale Campaigns Table
CREATE TABLE flash_sale_campaigns (
    id UUID PRIMARY KEY,
    seller_id UUID NOT NULL,
    product_id UUID NOT NULL,
    name VARCHAR(200) NOT NULL,
    description VARCHAR(2000),
    campaign_price NUMERIC(12, 2) NOT NULL,
    requested_quantity INTEGER NOT NULL,
    allocated_total_quantity INTEGER NOT NULL DEFAULT 0,
    allocated_remaining_quantity INTEGER NOT NULL DEFAULT 0,
    pending_quantity INTEGER NOT NULL DEFAULT 0,
    sold_quantity INTEGER NOT NULL DEFAULT 0,
    released_quantity INTEGER NOT NULL DEFAULT 0,
    per_customer_limit INTEGER NOT NULL DEFAULT 1,
    status VARCHAR(20) NOT NULL DEFAULT 'DRAFT',
    idempotency_key VARCHAR(64) NOT NULL,
    starts_at TIMESTAMP WITH TIME ZONE NOT NULL,
    ends_at TIMESTAMP WITH TIME ZONE NOT NULL,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL,
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL,

    CONSTRAINT fk_flash_sale_campaigns_seller FOREIGN KEY (seller_id) REFERENCES app_users (id) ON DELETE RESTRICT,
    CONSTRAINT fk_flash_sale_campaigns_product FOREIGN KEY (product_id) REFERENCES products (id) ON DELETE RESTRICT,
    CONSTRAINT uk_flash_sale_campaigns_seller_idempotency UNIQUE (seller_id, idempotency_key),
    CONSTRAINT chk_flash_sale_campaigns_price CHECK (campaign_price >= 0),
    CONSTRAINT chk_flash_sale_campaigns_requested_qty CHECK (requested_quantity > 0),
    CONSTRAINT chk_flash_sale_campaigns_allocated_total_non_neg CHECK (allocated_total_quantity >= 0),
    CONSTRAINT chk_flash_sale_campaigns_allocated_remaining_non_neg CHECK (allocated_remaining_quantity >= 0),
    CONSTRAINT chk_flash_sale_campaigns_pending_non_neg CHECK (pending_quantity >= 0),
    CONSTRAINT chk_flash_sale_campaigns_sold_non_neg CHECK (sold_quantity >= 0),
    CONSTRAINT chk_flash_sale_campaigns_released_non_neg CHECK (released_quantity >= 0),
    CONSTRAINT chk_flash_sale_campaigns_pending_lte_allocated_rem CHECK (pending_quantity <= allocated_remaining_quantity),
    CONSTRAINT chk_flash_sale_campaigns_allocated_total_matches_req CHECK (allocated_total_quantity = 0 OR allocated_total_quantity = requested_quantity),
    CONSTRAINT chk_flash_sale_campaigns_accounting_invariant CHECK (allocated_remaining_quantity + sold_quantity + released_quantity = allocated_total_quantity),
    CONSTRAINT chk_flash_sale_campaigns_per_customer_limit CHECK (per_customer_limit >= 1),
    CONSTRAINT chk_flash_sale_campaigns_time_window CHECK (ends_at > starts_at),
    CONSTRAINT chk_flash_sale_campaigns_status CHECK (status IN ('DRAFT', 'SCHEDULED', 'ACTIVE', 'ENDED', 'CANCELLED'))
);

CREATE INDEX idx_flash_sale_campaigns_seller_id ON flash_sale_campaigns (seller_id);
CREATE INDEX idx_flash_sale_campaigns_product_status ON flash_sale_campaigns (product_id, status);
CREATE INDEX idx_flash_sale_campaigns_status_dates ON flash_sale_campaigns (status, starts_at, ends_at);

-- 2. Flash Sale Customer Counters Table
CREATE TABLE flash_sale_customer_counters (
    campaign_id UUID NOT NULL,
    customer_id UUID NOT NULL,
    reserved_quantity INTEGER NOT NULL DEFAULT 0,
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL,

    PRIMARY KEY (campaign_id, customer_id),
    CONSTRAINT fk_flash_sale_customer_counters_campaign FOREIGN KEY (campaign_id) REFERENCES flash_sale_campaigns (id) ON DELETE RESTRICT,
    CONSTRAINT fk_flash_sale_customer_counters_customer FOREIGN KEY (customer_id) REFERENCES app_users (id) ON DELETE RESTRICT,
    CONSTRAINT chk_flash_sale_customer_counters_reserved_qty CHECK (reserved_quantity >= 0)
);

CREATE INDEX idx_flash_sale_customer_counters_customer ON flash_sale_customer_counters (customer_id);

-- 3. Flash Sale Reservations Table
CREATE TABLE flash_sale_reservations (
    id UUID PRIMARY KEY,
    campaign_id UUID NOT NULL,
    customer_id UUID NOT NULL,
    quantity INTEGER NOT NULL,
    status VARCHAR(20) NOT NULL DEFAULT 'PENDING',
    idempotency_key VARCHAR(64) NOT NULL,
    expires_at TIMESTAMP WITH TIME ZONE NOT NULL,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL,
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL,

    CONSTRAINT fk_flash_sale_reservations_campaign FOREIGN KEY (campaign_id) REFERENCES flash_sale_campaigns (id) ON DELETE RESTRICT,
    CONSTRAINT fk_flash_sale_reservations_customer FOREIGN KEY (customer_id) REFERENCES app_users (id) ON DELETE RESTRICT,
    CONSTRAINT uk_flash_sale_reservations_customer_idempotency UNIQUE (customer_id, idempotency_key),
    CONSTRAINT chk_flash_sale_reservations_quantity CHECK (quantity >= 1),
    CONSTRAINT chk_flash_sale_reservations_status CHECK (status IN ('PENDING', 'CONFIRMED', 'EXPIRED', 'CANCELLED'))
);

CREATE INDEX idx_flash_sale_reservations_campaign_status ON flash_sale_reservations (campaign_id, status);
CREATE INDEX idx_flash_sale_reservations_customer_status ON flash_sale_reservations (customer_id, status);
CREATE INDEX idx_flash_sale_reservations_pending_expires ON flash_sale_reservations (status, expires_at) WHERE status = 'PENDING';
