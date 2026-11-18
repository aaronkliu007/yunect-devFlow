CREATE TABLE tenant_administrators (
    tenant_id VARCHAR(64) NOT NULL,
    issuer VARCHAR(255) COLLATE utf8mb4_0900_bin NOT NULL,
    subject_id VARCHAR(255) COLLATE utf8mb4_0900_bin NOT NULL,
    enabled BOOLEAN NOT NULL DEFAULT TRUE,
    PRIMARY KEY (tenant_id, issuer, subject_id),
    FOREIGN KEY (tenant_id) REFERENCES tenant_registry(tenant_id)
) ENGINE=InnoDB DEFAULT CHARACTER SET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
