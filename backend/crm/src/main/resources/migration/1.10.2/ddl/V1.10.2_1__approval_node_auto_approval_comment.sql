SET SESSION innodb_lock_wait_timeout = 7200;

ALTER TABLE approval_node_approver
    ADD COLUMN auto_approval_comment VARCHAR(300) DEFAULT NULL COMMENT '自动通过或自动拒绝时的审批意见';

SET SESSION innodb_lock_wait_timeout = DEFAULT;
