CREATE TABLE market_closeout (
    market_ref VARCHAR(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL PRIMARY KEY,
    state_code VARCHAR(32) NOT NULL,
    latest_check_ref VARCHAR(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    version BIGINT NOT NULL,
    CONSTRAINT fk_closeout_market FOREIGN KEY (market_ref) REFERENCES food_market(market_ref),
    CONSTRAINT ck_closeout_state CHECK (state_code IN ('END_CHECKING','NORMAL_COMPLETED','MINIMAL_ARCHIVED')),
    CONSTRAINT ck_closeout_version CHECK (version>0)
) ENGINE=InnoDB;

CREATE TABLE market_end_check (
    check_id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    check_ref VARCHAR(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL UNIQUE,
    market_ref VARCHAR(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    open_rectifications INT NOT NULL,
    unhandled_inspections INT NOT NULL,
    pending_attendance INT NOT NULL,
    certification_snapshot JSON NOT NULL,
    result_code VARCHAR(32) NOT NULL,
    reason_summary VARCHAR(1000) NOT NULL,
    actor_account_id BIGINT NOT NULL,
    recorded_at DATETIME(6) NOT NULL,
    version BIGINT NOT NULL,
    UNIQUE KEY uq_end_check_version (market_ref,version),
    UNIQUE KEY uq_end_check_scope (check_ref,market_ref),
    CONSTRAINT fk_end_check_market FOREIGN KEY (market_ref) REFERENCES food_market(market_ref),
    CONSTRAINT fk_end_check_actor FOREIGN KEY (actor_account_id) REFERENCES user_account(account_id),
    CONSTRAINT ck_end_check_counts CHECK (open_rectifications>=0 AND unhandled_inspections>=0 AND pending_attendance>=0),
    CONSTRAINT ck_end_check_result CHECK (result_code IN ('END_CHECKING','NORMAL_COMPLETED','MINIMAL_ARCHIVED'))
) ENGINE=InnoDB;

ALTER TABLE market_closeout ADD CONSTRAINT fk_closeout_check
    FOREIGN KEY (latest_check_ref,market_ref) REFERENCES market_end_check(check_ref,market_ref);

CREATE TABLE participation_publication (
    publication_ref VARCHAR(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL PRIMARY KEY,
    onsite_id BIGINT NOT NULL UNIQUE,
    period_code VARCHAR(16) NOT NULL,
    state_code VARCHAR(16) NOT NULL,
    merchant_display_name VARCHAR(200) NULL,
    booth_display_name VARCHAR(200) NULL,
    basis_summary VARCHAR(1000) NOT NULL,
    merchant_confirmed BOOLEAN NOT NULL DEFAULT FALSE,
    version BIGINT NOT NULL,
    CONSTRAINT fk_publication_onsite FOREIGN KEY (onsite_id) REFERENCES onsite_participation(onsite_id),
    CONSTRAINT ck_publication_period CHECK (period_code IN ('ACTIVE','POST_EVENT')),
    CONSTRAINT ck_publication_state CHECK (state_code IN ('PENDING','PUBLISHED','WITHDRAWN')),
    CONSTRAINT ck_publication_fields CHECK (merchant_display_name IS NOT NULL OR booth_display_name IS NOT NULL),
    CONSTRAINT ck_publication_version CHECK (version>0)
) ENGINE=InnoDB;

CREATE TABLE participation_publication_history (
    history_id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    history_ref VARCHAR(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL UNIQUE,
    publication_ref VARCHAR(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    action_code VARCHAR(32) NOT NULL,
    snapshot_json JSON NOT NULL,
    actor_account_id BIGINT NOT NULL,
    recorded_at DATETIME(6) NOT NULL,
    version BIGINT NOT NULL,
    UNIQUE KEY uq_publication_history_version (publication_ref,version),
    CONSTRAINT fk_publication_history FOREIGN KEY (publication_ref) REFERENCES participation_publication(publication_ref),
    CONSTRAINT fk_publication_history_actor FOREIGN KEY (actor_account_id) REFERENCES user_account(account_id)
) ENGINE=InnoDB;
