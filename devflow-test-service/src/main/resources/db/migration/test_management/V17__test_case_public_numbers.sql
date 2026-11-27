ALTER TABLE test_case_heads ADD COLUMN public_number BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    ADD UNIQUE KEY uq_test_case_public_number (public_number);
