CREATE TABLE project_baseline_adjustments (
 seq BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY, baseline_id CHAR(36) NOT NULL,
 change_id CHAR(36) NOT NULL, delta_person_days DECIMAL(14,2) NOT NULL,
 approval_reference VARCHAR(255) NOT NULL, reason VARCHAR(4000) NOT NULL,
 actor_issuer VARCHAR(255) NOT NULL, actor_subject VARCHAR(255) NOT NULL, created_at DATETIME(6) NOT NULL,
 CONSTRAINT fk_baseline_adjustment FOREIGN KEY (baseline_id) REFERENCES project_baselines(id),
 UNIQUE KEY ux_baseline_change (baseline_id,change_id), INDEX ix_baseline_adjustment (baseline_id,seq)
) CHARACTER SET utf8mb4;
