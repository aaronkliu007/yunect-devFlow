CREATE TABLE local_api_keys (
  id CHAR(36) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
  account_id CHAR(36) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
  name VARCHAR(120) NOT NULL,
  key_hash CHAR(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
  scopes VARCHAR(255) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
  created_at DATETIME(6) NOT NULL,
  expires_at DATETIME(6) NOT NULL,
  revoked_at DATETIME(6),
  PRIMARY KEY (id),
  UNIQUE KEY uq_local_api_key_hash (key_hash),
  KEY ix_local_api_key_owner (account_id),
  CONSTRAINT fk_local_api_key_account FOREIGN KEY (account_id) REFERENCES local_accounts(id)
);
