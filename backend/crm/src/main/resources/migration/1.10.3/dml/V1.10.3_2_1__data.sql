-- set innodb lock wait timeout
SET SESSION innodb_lock_wait_timeout = 7200;

-- 存量消息保留原有顺序，无需回填登记序号。

SET SESSION innodb_lock_wait_timeout = DEFAULT;
