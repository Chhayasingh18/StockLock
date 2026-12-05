-- V4__add_product_image_public_id.sql
-- Store Cloudinary public_id alongside image_url for safe replacement and deletion

ALTER TABLE products
    ADD COLUMN image_public_id VARCHAR(255);
