CREATE TABLE work_item_discussion_draft (
    draft_id VARCHAR(36) NOT NULL PRIMARY KEY,
    tenant_id VARCHAR(128) NOT NULL,
    project_id VARCHAR(128) NOT NULL,
    owner_hash CHAR(64) NOT NULL,
    content TEXT NOT NULL,
    conversation_id VARCHAR(128) NOT NULL,
    expires_epoch_ms BIGINT NOT NULL
);
CREATE TABLE work_item_discussion_draft_message (
    draft_id VARCHAR(36) NOT NULL,
    source_order INTEGER NOT NULL,
    message_id VARCHAR(128) NOT NULL,
    PRIMARY KEY (draft_id, source_order),
    FOREIGN KEY (draft_id) REFERENCES work_item_discussion_draft(draft_id) ON DELETE CASCADE
);
