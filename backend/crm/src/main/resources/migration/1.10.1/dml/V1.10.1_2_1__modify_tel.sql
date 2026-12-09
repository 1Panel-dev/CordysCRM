-- set innodb lock wait timeout
SET SESSION innodb_lock_wait_timeout = 7200;


UPDATE sys_message_task t
    JOIN ( SELECT id, ROW_NUMBER() OVER ( PARTITION BY form_type ORDER BY id ASC ) AS new_pos FROM sys_message_task ) temp ON t.id = temp.id
    SET t.pos = temp.new_pos;


SET SESSION innodb_lock_wait_timeout = DEFAULT;