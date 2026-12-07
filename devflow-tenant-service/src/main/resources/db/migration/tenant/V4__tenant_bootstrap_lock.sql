CREATE TABLE tenant_bootstrap_lock (
  id INT NOT NULL PRIMARY KEY,
  completed BOOLEAN NOT NULL DEFAULT FALSE,
  CONSTRAINT chk_tenant_bootstrap_singleton CHECK (id = 1)
) ENGINE=InnoDB;
INSERT INTO tenant_bootstrap_lock(id) VALUES (1);
