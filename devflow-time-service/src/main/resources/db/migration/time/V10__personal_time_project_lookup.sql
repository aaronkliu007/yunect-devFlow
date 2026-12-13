CREATE INDEX time_entry_person_lookup
    ON time_entries (tenant_id(64), actor_issuer(128), actor_subject(128));
