-- RBAC 瘦身存量库迁移脚本（幂等）
-- 1) 保留 APPLIED 记录，去掉 sq_iam_role_menu / sq_iam_role_permission 的 stage 列与两阶段逻辑
-- 2) 去掉 sq_iam_role.applied_version
-- 3) 移除 sq_iam_permission_route、sq_iam_rbac_revision 与 management:role:apply 权限
-- 4) 清理零引用表 agentscope_sessions、agentscope_snapshots 与冗余索引

BEGIN;

DO $$
BEGIN
    IF EXISTS (
        SELECT 1 FROM information_schema.columns
        WHERE table_schema = 'squad' AND table_name = 'sq_iam_role_menu' AND column_name = 'stage'
    ) THEN
        DELETE FROM squad.sq_iam_role_menu WHERE stage <> 'APPLIED';
        ALTER TABLE squad.sq_iam_role_menu DROP CONSTRAINT IF EXISTS sq_iam_role_menu_role_id_menu_id_stage_key;
        ALTER TABLE squad.sq_iam_role_menu DROP COLUMN stage;
        ALTER TABLE squad.sq_iam_role_menu ADD CONSTRAINT sq_iam_role_menu_role_id_menu_id_key UNIQUE (role_id, menu_id);
    END IF;

    IF EXISTS (
        SELECT 1 FROM information_schema.columns
        WHERE table_schema = 'squad' AND table_name = 'sq_iam_role_permission' AND column_name = 'stage'
    ) THEN
        DELETE FROM squad.sq_iam_role_permission WHERE stage <> 'APPLIED';
        ALTER TABLE squad.sq_iam_role_permission DROP CONSTRAINT IF EXISTS sq_iam_role_permission_role_id_permission_code_stage_key;
        ALTER TABLE squad.sq_iam_role_permission DROP COLUMN stage;
        ALTER TABLE squad.sq_iam_role_permission ADD CONSTRAINT sq_iam_role_permission_role_id_permission_code_key UNIQUE (role_id, permission_code);
    END IF;
END $$;

ALTER TABLE squad.sq_iam_role DROP COLUMN IF EXISTS applied_version;
DROP TABLE IF EXISTS squad.sq_iam_permission_route;
DROP TABLE IF EXISTS squad.sq_iam_rbac_revision;
DELETE FROM squad.sq_iam_role_permission WHERE permission_code = 'management:role:apply';
DELETE FROM squad.sq_iam_permission WHERE code = 'management:role:apply';

DROP TABLE IF EXISTS squad.agentscope_sessions;
DROP TABLE IF EXISTS squad.agentscope_snapshots;
DROP INDEX IF EXISTS squad.agentscope_store_namespace_idx;
DROP INDEX IF EXISTS squad.idx_skill_version_skill;
DROP TABLE IF EXISTS squad.sq_skill_version;
ALTER TABLE squad.sq_skill DROP COLUMN IF EXISTS latest_version_id;
ALTER TABLE squad.sq_skill DROP COLUMN IF EXISTS latest_version_no;

COMMIT;
