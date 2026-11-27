ALTER TABLE design_artifact_heads ADD COLUMN public_number BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    ADD UNIQUE KEY uq_design_artifact_public_number (public_number);
