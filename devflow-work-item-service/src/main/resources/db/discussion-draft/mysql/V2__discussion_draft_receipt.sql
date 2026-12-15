CREATE TABLE work_item_discussion_draft_receipt (
    draft_id CHAR(36) CHARACTER SET ascii COLLATE ascii_bin NOT NULL PRIMARY KEY,
    request_hash CHAR(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    work_item_id CHAR(36) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    tenant_id VARCHAR(128) COLLATE utf8mb4_0900_bin NOT NULL,
    project_id VARCHAR(128) COLLATE utf8mb4_0900_bin NOT NULL,
    owner_hash CHAR(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    conversation_id VARCHAR(128) COLLATE utf8mb4_0900_bin NOT NULL
) ENGINE=InnoDB DEFAULT CHARACTER SET=utf8mb4 COLLATE=utf8mb4_0900_bin;
CREATE TABLE work_item_discussion_receipt_message (
    draft_id CHAR(36) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    source_order INTEGER NOT NULL,
    message_id VARCHAR(128) COLLATE utf8mb4_0900_bin NOT NULL,
    PRIMARY KEY (draft_id, source_order),
    FOREIGN KEY (draft_id) REFERENCES work_item_discussion_draft_receipt(draft_id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARACTER SET=utf8mb4 COLLATE=utf8mb4_0900_bin;
