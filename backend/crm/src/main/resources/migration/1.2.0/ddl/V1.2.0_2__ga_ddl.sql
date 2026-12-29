-- set innodb lock wait timeout
SET SESSION innodb_lock_wait_timeout = 7200;

CREATE TABLE sys_ui_settings
(
    `param_key`       VARCHAR(100) NOT NULL COMMENT 'key',
    `param_value`     VARCHAR(255) COMMENT 'value',
    `type`            VARCHAR(100) NOT NULL DEFAULT 'text' COMMENT 'type',
    `organization_id` VARCHAR(32)  NOT NULL COMMENT '组织ID',
    PRIMARY KEY (param_key)
) COMMENT = '界面设置'
ENGINE = InnoDB
DEFAULT CHARSET = utf8mb4
COLLATE = utf8mb4_general_ci;

CREATE INDEX idx_organization_id ON sys_ui_settings (organization_id ASC);

-- set innodb lock wait timeout to default
SET SESSION innodb_lock_wait_timeout = DEFAULT;
