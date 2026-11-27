ALTER TABLE requirement_heads ADD COLUMN public_number BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    ADD UNIQUE KEY uq_requirement_public_number (public_number);
