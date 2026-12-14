-- set innodb lock wait timeout
SET SESSION innodb_lock_wait_timeout = 7200;

ALTER TABLE sys_message_task ADD COLUMN pos BIGINT DEFAULT NULL;

CREATE TABLE rich_text_image (
    id varchar(32) NOT NULL,
    organization_id varchar(32) NOT NULL,
    form_id varchar(32) NOT NULL,
    upload_field_id varchar(32) NOT NULL,
    upload_user varchar(32) NOT NULL,
    resource_id varchar(32) DEFAULT NULL,
    mime varchar(32) NOT NULL,
    file_size bigint NOT NULL,
    status varchar(16) NOT NULL,
    expires_at bigint DEFAULT NULL,
    PRIMARY KEY (id),
    KEY idx_rich_text_image_expiration (status, expires_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE rich_text_image_ref (
    image_id varchar(32) NOT NULL,
    organization_id varchar(32) NOT NULL,
    form_id varchar(32) NOT NULL,
    resource_id varchar(32) NOT NULL,
    source_type varchar(24) NOT NULL,
    source_id varchar(32) NOT NULL,
    field_id varchar(32) NOT NULL,
    snapshot_readable boolean NOT NULL DEFAULT false,
    PRIMARY KEY (organization_id, source_type, source_id, form_id, field_id, image_id),
    KEY idx_rich_text_ref_image (image_id),
    KEY idx_rich_text_ref_field (organization_id, form_id, source_type, field_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE rich_text_image_cleanup (
    image_id varchar(32) NOT NULL,
    attempts int NOT NULL DEFAULT 0,
    next_run_at bigint NOT NULL,
    PRIMARY KEY (image_id),
    KEY idx_rich_text_cleanup_due (next_run_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

-- set innodb lock wait timeout to default
SET SESSION innodb_lock_wait_timeout = DEFAULT;