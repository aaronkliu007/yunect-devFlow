CREATE TABLE local_auth_sessions (
  token_hash CHAR(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
  account_id CHAR(36) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
  created_at DATETIME(6) NOT NULL,
  expires_at DATETIME(6) NOT NULL,
  PRIMARY KEY (token_hash),
  KEY ix_local_sessions_account (account_id),
  KEY ix_local_sessions_expiry (expires_at),
  CONSTRAINT fk_local_session_account FOREIGN KEY (account_id) REFERENCES local_accounts(id)
);
