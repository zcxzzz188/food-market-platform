ALTER TABLE onsite_allocation ADD COLUMN merchant_id BIGINT NULL AFTER market_id;

UPDATE onsite_allocation l
JOIN onsite_participation s ON s.onsite_id=l.onsite_id
JOIN activity_application a ON a.application_id=s.application_id
SET l.merchant_id=a.merchant_id;

ALTER TABLE onsite_allocation
    MODIFY merchant_id BIGINT NOT NULL,
    ADD UNIQUE KEY uq_onsite_market_merchant (market_id,merchant_id,current_slot),
    ADD CONSTRAINT fk_onsite_allocation_merchant FOREIGN KEY (merchant_id) REFERENCES merchant(merchant_id);
