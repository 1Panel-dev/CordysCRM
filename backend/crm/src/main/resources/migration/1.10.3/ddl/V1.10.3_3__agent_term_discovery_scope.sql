-- 部分环境已存在组织字段或索引。只补齐缺失项，保留已归属记录与历史重复项。
SET @discovery_ddl = CONCAT_WS(', ',
    IF(EXISTS (
        SELECT 1 FROM information_schema.COLUMNS
        WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'agent_term_discovery' AND COLUMN_NAME = 'organization_id'
    ), NULL, 'ADD COLUMN organization_id VARCHAR(32) CHARACTER SET utf8mb4 COLLATE utf8mb4_bin DEFAULT NULL COMMENT ''组织ID，未归属时不可见'''),
    IF(EXISTS (
        SELECT 1 FROM information_schema.STATISTICS
        WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'agent_term_discovery' AND INDEX_NAME = 'idx_term_discovery_org_term'
    ), NULL, 'ADD INDEX idx_term_discovery_org_term (organization_id, free_term)'),
    IF(EXISTS (
        SELECT 1 FROM information_schema.STATISTICS
        WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'agent_term_discovery' AND INDEX_NAME = 'idx_term_discovery_org_time'
    ), NULL, 'ADD INDEX idx_term_discovery_org_time (organization_id, create_time, id)')
);
SET @sql = IF(@discovery_ddl = '', 'SELECT 1', CONCAT('ALTER TABLE agent_term_discovery ', @discovery_ddl));
PREPARE stmt FROM @sql;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;

-- 仅在系统中恰有一个组织时归属旧数据。多组织或空组织库保留 NULL，禁止猜测默认组织。
UPDATE agent_term_discovery AS discovery
JOIN (SELECT MIN(id) AS id FROM sys_organization HAVING COUNT(*) = 1) AS sole_org ON 1 = 1
SET discovery.organization_id = sole_org.id
WHERE discovery.organization_id IS NULL;
