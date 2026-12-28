INSERT INTO customer (id, name, owner, organization_id, create_time, update_time, create_user, update_user)
VALUES ('plan-owner-customer', 'plan-owner-fixture', 'admin', '100001', 1000, 1000, 'admin', 'admin');

-- 按预计开始时间倒序，第二条计划保留已不存在的负责人 ID。
INSERT INTO follow_up_plan (id, customer_id, type, organization_id, owner, estimated_time, content, method,
                            status, create_time, update_time, create_user, update_user)
VALUES ('plan-active', 'plan-owner-customer', 'CUSTOMER', '100001', 'admin', 2000, 'active', 'phone',
        'PREPARED', 1000, 1000, 'admin', 'admin'),
       ('plan-former', 'plan-owner-customer', 'CUSTOMER', '100001', 'former-owner', 1000, 'history', 'phone',
        'PREPARED', 1000, 1000, 'admin', 'admin');
