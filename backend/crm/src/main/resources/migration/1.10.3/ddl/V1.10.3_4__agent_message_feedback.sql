-- 点踩信息独立于消息正文，随原会话删除。历史记录只保留过评价状态和最后更新时间。
-- 部分环境先独立升级反馈功能。自动迁移时不重复添加字段、索引或覆盖实际反馈时间。
SET @feedback_ddl = CONCAT_WS(', ',
    IF(EXISTS (
        SELECT 1 FROM information_schema.COLUMNS
        WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'agent_message' AND COLUMN_NAME = 'feedback_reasons'
    ), NULL, 'ADD COLUMN feedback_reasons VARCHAR(128) DEFAULT NULL COMMENT ''点踩原因代码，英文逗号分隔'''),
    IF(EXISTS (
        SELECT 1 FROM information_schema.COLUMNS
        WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'agent_message' AND COLUMN_NAME = 'feedback_description'
    ), NULL, 'ADD COLUMN feedback_description VARCHAR(200) DEFAULT NULL COMMENT ''点踩补充说明，仅在本系统内使用'''),
    IF(EXISTS (
        SELECT 1 FROM information_schema.COLUMNS
        WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'agent_message' AND COLUMN_NAME = 'feedback_time'
    ), NULL, 'ADD COLUMN feedback_time BIGINT DEFAULT NULL COMMENT ''点踩时间（毫秒）'''),
    IF(EXISTS (
        SELECT 1 FROM information_schema.STATISTICS
        WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'agent_message' AND INDEX_NAME = 'idx_agent_message_feedback'
    ), NULL, 'ADD INDEX idx_agent_message_feedback (organization_id, helpful, feedback_time, id)')
);
SET @sql = IF(@feedback_ddl = '', 'SELECT 1', CONCAT('ALTER TABLE agent_message ', @feedback_ddl));
PREPARE stmt FROM @sql;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;

UPDATE agent_message
SET feedback_time = update_time
WHERE helpful = 0 AND role = 'ASSISTANT' AND feedback_time IS NULL;
