-- set innodb lock wait timeout
SET SESSION innodb_lock_wait_timeout = 7200;

-- 合同 ID 和金额转成的字符串可能使用不同排序规则，各字段分开写入并统一提交。
START TRANSACTION;

-- 按组织解析字段。缺失映射时由 field_id 非空约束阻止迁移，重复映射时标量子查询报错。
INSERT INTO contract_invoice_field (id, resource_id, field_id, field_value)
SELECT UUID_SHORT(), i.id, (
    SELECT f.id FROM sys_module_form form
    JOIN sys_module_field f ON f.form_id = form.id
    WHERE form.organization_id = i.organization_id AND form.form_key = 'invoice'
      AND f.internal_key = 'invoiceContract'
), i.contract_id
FROM contract_invoice i WHERE i.contract_id IS NOT NULL;

INSERT INTO contract_invoice_field (id, resource_id, field_id, field_value)
SELECT UUID_SHORT(), i.id, (
    SELECT f.id FROM sys_module_form form
    JOIN sys_module_field f ON f.form_id = form.id
    WHERE form.organization_id = i.organization_id AND form.form_key = 'invoice'
      AND f.internal_key = 'invoiceAmount'
), CAST(i.amount AS CHAR)
FROM contract_invoice i WHERE i.amount IS NOT NULL;

INSERT INTO contract_payment_record_field (id, resource_id, field_id, field_value)
SELECT UUID_SHORT(), r.id, (
    SELECT f.id FROM sys_module_form form
    JOIN sys_module_field f ON f.form_id = form.id
    WHERE form.organization_id = r.organization_id AND form.form_key = 'contractPaymentRecord'
      AND f.internal_key = 'contractPaymentRecordContract'
), r.contract_id
FROM contract_payment_record r WHERE r.contract_id IS NOT NULL;

INSERT INTO contract_payment_plan_field (id, resource_id, field_id, field_value)
SELECT UUID_SHORT(), p.id, (
    SELECT f.id FROM sys_module_form form
    JOIN sys_module_field f ON f.form_id = form.id
    WHERE form.organization_id = p.organization_id AND form.form_key = 'contractPaymentPlan'
      AND f.internal_key = 'contractPaymentPlanContract'
), p.contract_id
FROM contract_payment_plan p WHERE p.contract_id IS NOT NULL;

COMMIT;

-- ga_ddl 先于本脚本执行，必须在历史值回填成功后再删除主表列。
ALTER TABLE contract_invoice
    DROP COLUMN contract_id,
    DROP COLUMN amount;

ALTER TABLE contract_payment_record DROP COLUMN contract_id;
ALTER TABLE contract_payment_plan DROP COLUMN contract_id;

SET SESSION innodb_lock_wait_timeout = DEFAULT;
