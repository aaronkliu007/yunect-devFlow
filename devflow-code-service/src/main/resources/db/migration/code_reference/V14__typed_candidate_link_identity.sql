ALTER TABLE code_gitlab_typed_candidates ADD COLUMN resolved_link_id CHAR(36) CHARACTER SET ascii COLLATE ascii_bin NULL;
UPDATE code_gitlab_typed_candidates x JOIN code_business_object_links z
 ON z.event_id=x.event_id AND z.revision=x.revision AND z.object_type=x.object_type AND z.object_id=x.resolved_item_id
 SET x.resolved_link_id=z.id WHERE x.object_type IN ('REQ','CASE') AND x.state='LINKED';
