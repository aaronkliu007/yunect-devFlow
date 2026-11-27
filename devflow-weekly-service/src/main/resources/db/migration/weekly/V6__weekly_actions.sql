CREATE TABLE weekly_report_actions (
 report_id CHAR(36) NOT NULL, item_id CHAR(36) NOT NULL, active BOOLEAN NOT NULL, version BIGINT NOT NULL,
 PRIMARY KEY (report_id,item_id), CONSTRAINT fk_weekly_action_report FOREIGN KEY (report_id) REFERENCES weekly_project_reports(id)
) CHARACTER SET utf8mb4;
CREATE TABLE weekly_action_history (
 report_id CHAR(36) NOT NULL, item_id CHAR(36) NOT NULL, version BIGINT NOT NULL, active BOOLEAN NOT NULL,
 expected_version BIGINT NOT NULL, request_id CHAR(36) NOT NULL, actor_issuer VARCHAR(255) NOT NULL,
 actor_subject VARCHAR(255) NOT NULL, changed_at DATETIME(6) NOT NULL,
 PRIMARY KEY (report_id,item_id,version), UNIQUE KEY ux_weekly_action_request (report_id,request_id),
 CONSTRAINT fk_weekly_action_history FOREIGN KEY (report_id,item_id) REFERENCES weekly_report_actions(report_id,item_id)
) CHARACTER SET utf8mb4;
