CREATE TABLE local_bootstrap_lock (
  id INT NOT NULL PRIMARY KEY,
  completed BOOLEAN NOT NULL DEFAULT FALSE,
  CONSTRAINT chk_local_bootstrap_lock_singleton CHECK (id = 1)
);
INSERT INTO local_bootstrap_lock(id) VALUES (1);
