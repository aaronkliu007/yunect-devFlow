CREATE TABLE ai_run_results (
    run_id CHAR(36) PRIMARY KEY,
    content MEDIUMTEXT NOT NULL,
    CONSTRAINT fk_ai_result_run FOREIGN KEY (run_id) REFERENCES ai_runs(id)
) CHARACTER SET utf8mb4;
