-- set innodb lock wait timeout
SET SESSION innodb_lock_wait_timeout = 7200;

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
    dispatch_token_hash CHAR(64) DEFAULT NULL COMMENT '仅在本轮可执行期间核验内部动作登记',
    run_id VARCHAR(32) DEFAULT NULL,
    cancel_requested TINYINT(1) NOT NULL DEFAULT 0,
    archive_status VARCHAR(16) NOT NULL COMMENT 'PENDING / SAVED / SKIPPED',
    archive_due_at BIGINT DEFAULT NULL COMMENT '下次允许补查原运行的毫秒时间',
    archive_attempts INT NOT NULL DEFAULT 0 COMMENT '补查次数，仅用于退避',
    create_time BIGINT NOT NULL,
    update_time BIGINT NOT NULL,
    PRIMARY KEY (registration_seq),
    UNIQUE KEY uk_agent_request_scope (organization_id, user_id, request_id),
    UNIQUE KEY uk_agent_request_run (run_id),
    KEY idx_agent_request_conversation (organization_id, user_id, conversation_id),
    KEY idx_agent_request_due (archive_status, archive_due_at, registration_seq)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_bin COMMENT = 'AI 助手流式请求登记与派发';

-- 旧消息的登记序号保持为空，仍按原始时间和主键排序。
ALTER TABLE agent_message
    ADD COLUMN registration_seq BIGINT DEFAULT NULL COMMENT '与本轮请求一同登记，用户与助手消息共享序号';

-- 每次提案都有独立身份。同一轮可有多次创建，相同提案只能有一个决定。
CREATE TABLE agent_chat_action (
    write_id CHAR(32) NOT NULL,
    registration_seq BIGINT NOT NULL,
    dispatch_version BIGINT NOT NULL,
    proposal_id VARCHAR(64) NOT NULL,
    interaction_id VARCHAR(64) NOT NULL,
    proposal_digest CHAR(64) NOT NULL,
    preview_version INT NOT NULL DEFAULT 1,
    preview MEDIUMTEXT COMMENT '本次展示的预览内容，归档或删除时清空',
    decision VARCHAR(16) DEFAULT NULL COMMENT 'CONFIRMED / CANCELLED',
    expires_at BIGINT NOT NULL,
    decided_at BIGINT DEFAULT NULL,
    delivered_at BIGINT DEFAULT NULL,
    delivery_due_at BIGINT DEFAULT NULL COMMENT '仅重投已保存且原运行仍在等待的决定',
    create_time BIGINT NOT NULL,
    PRIMARY KEY (write_id),
    UNIQUE KEY uk_agent_action_proposal (registration_seq, proposal_id),
    UNIQUE KEY uk_agent_action_interaction (interaction_id),
    KEY idx_agent_action_delivery (delivery_due_at, expires_at)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_bin COMMENT = 'AI 助手写入提案与确认';

CREATE TABLE agent_chat_action_item (
    write_id CHAR(32) NOT NULL,
    item_no INT NOT NULL,
    tool VARCHAR(48) NOT NULL,
    module_key VARCHAR(48) NOT NULL,
    proof_hash CHAR(64) NOT NULL COMMENT '每笔授权单独校验，原凭据不落库',
    arguments_json MEDIUMTEXT COMMENT '批准的完整工具参数，归档或删除时清空',
    target_versions TEXT COMMENT '按记录 ID 保存确认前版本，归档或删除时清空',
    PRIMARY KEY (write_id, item_no)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_bin COMMENT = 'AI 助手批准的写入参数';

-- 单个批次可以包含多次 HTTP 删除。同一目标只允许随业务事务提交一次。
CREATE TABLE agent_chat_write_receipt (
    write_id CHAR(32) NOT NULL,
    item_no INT NOT NULL,
    target_id VARCHAR(64) NOT NULL COMMENT '新增时使用空字符串占位',
    record_id VARCHAR(64) DEFAULT NULL COMMENT '提交时能确认的记录号',
    submitted_at BIGINT NOT NULL COMMENT '本地提交凭据，业务生效状态需独立核对',
    PRIMARY KEY (write_id, item_no, target_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_bin COMMENT = 'AI 助手本地写入回执';

SET SESSION innodb_lock_wait_timeout = DEFAULT;
