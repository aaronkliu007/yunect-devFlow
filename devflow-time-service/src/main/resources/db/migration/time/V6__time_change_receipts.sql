CREATE TABLE time_change_receipts (
    receipt_key CHAR(64) CHARACTER SET ascii COLLATE ascii_bin PRIMARY KEY,
    request_digest CHAR(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    entry_id CHAR(36) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    item_id CHAR(36) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    work_date DATE NOT NULL,
    hours DECIMAL(4,2) NOT NULL,
    activity VARCHAR(80) NOT NULL,
    description VARCHAR(1000) NOT NULL,
    version BIGINT NOT NULL,
    voided BOOLEAN NOT NULL
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
