CREATE TABLE tenant_registry (
    tenant_id VARCHAR(64) NOT NULL,
    display_name VARCHAR(160) NOT NULL,
    status VARCHAR(32) NOT NULL,
    created_at TIMESTAMP(6) NOT NULL,
    updated_at TIMESTAMP(6) NOT NULL,
    CONSTRAINT pk_tenant_registry PRIMARY KEY (tenant_id),
    CONSTRAINT chk_tenant_registry_status CHECK (status IN ('ACTIVE', 'SUSPENDED'))
) ENGINE = InnoDB
  DEFAULT CHARACTER SET = utf8mb4
  COLLATE = utf8mb4_0900_ai_ci;
