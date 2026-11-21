-- V23: Add structured courier tracking fields to orders table.
-- tracking_note (free text, existing) is kept for backwards compatibility.
-- courier_name and tracking_number give structured access to courier info
-- set when admin dispatches a physical order (fulfillment_status -> SHIPPED).

ALTER TABLE orders
    ADD COLUMN IF NOT EXISTS courier_name    VARCHAR(100),
    ADD COLUMN IF NOT EXISTS tracking_number VARCHAR(100);
