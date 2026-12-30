-- 使用 psql -v manager_phone=手机号 -f deploy/db/management-bootstrap.sql 显式授权已有账号。
-- 不创建普通账号，不修改密码或登录状态，不在应用启动时执行。
BEGIN;
UPDATE squad.sq_iam_rbac_revision
SET version = version + 1,
    last_update_time = CURRENT_TIMESTAMP
WHERE code = 'authorization';
INSERT INTO squad.sq_iam_user_role (user_id, role_id, status)
SELECT user_id, 'role-platform-admin', 'ACTIVE'
FROM squad.sq_iam_user
WHERE phone = :'manager_phone'
  AND status = 'ACTIVE'
  AND deleted_at IS NULL
ON CONFLICT (user_id, role_id)
DO UPDATE SET status = 'ACTIVE', last_update_time = CURRENT_TIMESTAMP;
UPDATE squad.sq_iam_user
SET rbac_version = rbac_version + 1
WHERE phone = :'manager_phone' AND status = 'ACTIVE' AND deleted_at IS NULL;
COMMIT;
