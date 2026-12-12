CREATE INDEX ix_test_review_requester ON test_case_reviews(requester_issuer(100), requester_subject(100), status, id);
