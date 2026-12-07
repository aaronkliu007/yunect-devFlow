CREATE TABLE local_auth_login_buckets (
  bucket_key CHAR(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
  attempts INT NOT NULL,
  window_end DATETIME(6) NOT NULL,
  PRIMARY KEY (bucket_key),
  KEY ix_local_auth_bucket_expiry (window_end)
);
