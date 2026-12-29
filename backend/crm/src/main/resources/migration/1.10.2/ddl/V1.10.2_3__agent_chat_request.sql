-- 流式对话先登记再派发。请求号区分大小写，组织与用户必须同时匹配。
CREATE TABLE agent_chat_request (
    registration_seq BIGINT NOT NULL AUTO_INCREMENT COMMENT '会话锁内登记，供消息按请求顺序归档',
    organization_id VARCHAR(32) NOT NULL,
    user_id VARCHAR(32) NOT NULL,
    request_id VARCHAR(160) NOT NULL,
    conversation_id VARCHAR(32) DEFAULT NULL COMMENT '先于登记的取消没有会话号',
    input_version INT NOT NULL DEFAULT 1 COMMENT '输入快照格式版本',
    input_digest CHAR(64) DEFAULT NULL COMMENT '登记输入摘要',
    input_snapshot MEDIUMTEXT COMMENT '本轮输入、页面上下文和附件引用，不含内联文件',
    policy_snapshot TEXT COMMENT '本轮模型、工具选择和展示策略，不含地址、凭证和请求头',
    dispatch_state VARCHAR(20) NOT NULL COMMENT 'REGISTERED / DISPATCHING / BOUND / CANCELLED / REJECTED / DELETED',
    dispatch_version BIGINT NOT NULL DEFAULT 0 COMMENT '领取派发权时递增，绑定运行必须核对此版本',
    run_id VARCHAR(32) DEFAULT NULL,
    cancel_requested TINYINT(1) NOT NULL DEFAULT 0,
    archive_status VARCHAR(16) NOT NULL COMMENT 'PENDING / SAVED / SKIPPED',
    create_time BIGINT NOT NULL,
    update_time BIGINT NOT NULL,
    PRIMARY KEY (registration_seq),
    UNIQUE KEY uk_agent_request_scope (organization_id, user_id, request_id),
    UNIQUE KEY uk_agent_request_run (run_id),
    KEY idx_agent_request_conversation (organization_id, user_id, conversation_id),
    KEY idx_agent_request_archive (archive_status, update_time)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_bin COMMENT = 'AI 助手流式请求登记与派发';
