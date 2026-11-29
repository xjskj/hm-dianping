CREATE TABLE tb_reservation (
    id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT PRIMARY KEY,
    user_id BIGINT UNSIGNED NOT NULL,
    shop_id BIGINT UNSIGNED NOT NULL,
    visit_at DATETIME NOT NULL,
    party_size INT NOT NULL,
    status VARCHAR(16) NOT NULL DEFAULT 'BOOKED',
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    active_slot DATETIME GENERATED ALWAYS AS (CASE WHEN status = 'BOOKED' THEN visit_at END) STORED,
    UNIQUE KEY uk_reservation_active (user_id, shop_id, active_slot),
    KEY idx_reservation_user (user_id, visit_at),
    KEY idx_reservation_shop (shop_id, visit_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE tb_shop_review (
    id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT PRIMARY KEY,
    shop_id BIGINT UNSIGNED NOT NULL,
    user_id BIGINT UNSIGNED NOT NULL,
    rating TINYINT UNSIGNED NOT NULL,
    content VARCHAR(1000) NOT NULL,
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    UNIQUE KEY uk_review_user_shop (user_id, shop_id),
    KEY idx_review_shop (shop_id, id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE tb_shop_operator (
    user_id BIGINT UNSIGNED NOT NULL,
    shop_id BIGINT UNSIGNED NOT NULL,
    PRIMARY KEY (user_id, shop_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
