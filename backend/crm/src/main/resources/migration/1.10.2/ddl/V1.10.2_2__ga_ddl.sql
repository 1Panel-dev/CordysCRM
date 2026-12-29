-- set innodb lock wait timeout
SET SESSION innodb_lock_wait_timeout = 7200;

-- 合同 ID 最长 32 位，替代各主表的 idx_contract_id，支持按合同反查关联记录。
CREATE INDEX idx_invoice_field_value ON contract_invoice_field (field_value(32), field_id, resource_id);
CREATE INDEX idx_record_field_value ON contract_payment_record_field (field_value(32), field_id, resource_id);
CREATE INDEX idx_plan_field_value ON contract_payment_plan_field (field_value(32), field_id, resource_id);

-- AI 执行日志默认按时间分页，筛选失败等少量记录时按状态缩小扫描范围。
ALTER TABLE agent_trace
    ADD INDEX idx_agent_trace_org_call_time (organization_id, call_time),
    ADD INDEX idx_agent_trace_org_status_time (organization_id, status, call_time);

-- 旧版主表输入原位扩容为二进制，兼容历史 UTF-8 和新写入的 ZIP。保留空值约束，新版不补建此列。
SET @sql = IFNULL((
    SELECT CONCAT('ALTER TABLE agent_trace MODIFY COLUMN prompt MEDIUMBLOB ',
                  IF(IS_NULLABLE = 'NO', 'NOT NULL', 'NULL'), ' COMMENT ''原始输入''')
    FROM information_schema.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE()
      AND TABLE_NAME = 'agent_trace'
      AND COLUMN_NAME = 'prompt'
      AND DATA_TYPE IN ('varchar', 'text', 'mediumtext', 'blob')
), 'SELECT 1');
PREPARE stmt FROM @sql;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;

-- 两版均有响应列，新版另有输入列。一次 ALTER 只扩大已有 BLOB，避免重复重建详情表。
SET @sql = (
    SELECT IFNULL(CONCAT('ALTER TABLE agent_trace_event ',
        GROUP_CONCAT(
            CONCAT('MODIFY COLUMN ', COLUMN_NAME, ' MEDIUMBLOB ',
                   IF(IS_NULLABLE = 'NO', 'NOT NULL', 'NULL'),
                   IF(COLUMN_NAME = 'prompt', ' COMMENT ''原始输入''', ' COMMENT ''响应内容'''))
            ORDER BY ORDINAL_POSITION SEPARATOR ', '
        )), 'SELECT 1')
    FROM information_schema.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE()
      AND TABLE_NAME = 'agent_trace_event'
      AND COLUMN_NAME IN ('prompt', 'trace')
      AND DATA_TYPE = 'blob'
);
PREPARE stmt FROM @sql;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;

-- add auto approval comment
ALTER TABLE approval_node_approver
    ADD COLUMN auto_approval_comment VARCHAR(300) DEFAULT NULL COMMENT '自动通过或自动拒绝时的审批意见';


ALTER TABLE contract ADD COLUMN last_stage VARCHAR(32) DEFAULT NULL COMMENT '上次修改前的阶段';
ALTER TABLE sales_order ADD COLUMN last_stage VARCHAR(32) DEFAULT NULL COMMENT '上次修改前的阶段';

SET SESSION innodb_lock_wait_timeout = DEFAULT;
