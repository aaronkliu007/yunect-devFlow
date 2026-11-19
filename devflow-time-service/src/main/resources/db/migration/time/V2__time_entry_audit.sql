ALTER TABLE time_entries
    ADD COLUMN original_work_date DATE NULL,
    ADD COLUMN original_hours DECIMAL(4,2) NULL,
    ADD COLUMN original_activity VARCHAR(80) NULL,
    ADD COLUMN original_description VARCHAR(1000) NULL,
    ADD COLUMN version BIGINT NOT NULL DEFAULT 1,
    ADD COLUMN voided BOOLEAN NOT NULL DEFAULT FALSE;
UPDATE time_entries SET original_work_date=work_date, original_hours=hours, original_activity=activity, original_description=description;
ALTER TABLE time_entries MODIFY original_work_date DATE NOT NULL, MODIFY original_hours DECIMAL(4,2) NOT NULL,
    MODIFY original_activity VARCHAR(80) NOT NULL, MODIFY original_description VARCHAR(1000) NOT NULL;
CREATE TABLE time_entry_history (
    entry_key CHAR(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    version BIGINT NOT NULL,
    action VARCHAR(16) NOT NULL,
    actor_issuer VARCHAR(512) NOT NULL,
    actor_subject VARCHAR(255) NOT NULL,
    reason VARCHAR(500) NOT NULL,
    previous_date DATE NOT NULL,
    previous_hours DECIMAL(4,2) NOT NULL,
    previous_activity VARCHAR(80) NOT NULL,
    previous_description VARCHAR(1000) NOT NULL,
    new_work_date DATE NOT NULL,
    current_hours DECIMAL(4,2) NOT NULL,
    current_activity VARCHAR(80) NOT NULL,
    current_description VARCHAR(1000) NOT NULL,
    changed_at DATETIME(6) NOT NULL,
    PRIMARY KEY (entry_key, version)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
