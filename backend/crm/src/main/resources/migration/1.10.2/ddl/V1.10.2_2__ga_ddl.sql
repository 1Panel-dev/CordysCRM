-- set innodb lock wait timeout
SET SESSION innodb_lock_wait_timeout = 7200;

-- 合同 ID 最长 32 位，替代各主表的 idx_contract_id，支持按合同反查关联记录。
CREATE INDEX idx_invoice_field_value ON contract_invoice_field (field_value(32), field_id, resource_id);
CREATE INDEX idx_record_field_value ON contract_payment_record_field (field_value(32), field_id, resource_id);
CREATE INDEX idx_plan_field_value ON contract_payment_plan_field (field_value(32), field_id, resource_id);

-- add auto approval comment
ALTER TABLE approval_node_approver
    ADD COLUMN auto_approval_comment VARCHAR(300) DEFAULT NULL COMMENT '自动通过或自动拒绝时的审批意见';

SET SESSION innodb_lock_wait_timeout = DEFAULT;
