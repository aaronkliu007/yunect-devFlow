CREATE INDEX ix_design_review_requester ON design_artifact_reviews(requester_issuer(100),requester_subject(100),status,id);
