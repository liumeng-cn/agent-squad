-- ============================================================================
-- D02 本地开发库受控收敛脚本（仅生成，未执行）
--
-- 用途：
--   仅用于把「已有旧版结构的本地开发库」收敛到当前
--   server/v2-server/src/main/resources/db/migration/V1__baseline.sql 的最终表结构，
--   覆盖 sq_tool_version、sq_agent_version_tool、sq_agent_version_subagent 三张表。
--
-- 约束与保证：
--   1. 保留现有数据：先按旧版本外键列关联回填新业务 ID 列，再收紧约束、删除旧列；
--      若存在无法回填的行，SET NOT NULL / ADD CONSTRAINT 会失败并整体回滚，不丢数据。
--   2. 全流程包在 BEGIN; ... COMMIT; 单事务内，任一步失败整体回滚。
--   3. 幂等可重复执行：回填与删列以列是否存在为守卫，约束先 DROP IF EXISTS 再重建，
--      索引使用 CREATE INDEX IF NOT EXISTS / DROP INDEX IF EXISTS。
--   4. 全程不使用悲观查询锁，并发一致性由事务与约束保证。
--   5. 本脚本只面向本地开发库；严禁在共享环境或生产库执行。
--
-- 与基线的差异说明：
--   ck_tool_version_implementation 与当前 V1__baseline.sql 完全一致
--   （允许 MCP 工具草稿态 mcp_server_id 为空）。
-- ============================================================================

BEGIN;

-- ----------------------------------------------------------------------------
-- 1. sq_tool_version：回填 mcp_server_id，重建实现方式校验约束，删除旧版本外键列
-- ----------------------------------------------------------------------------

-- 1.1 旧列 mcp_server_version_id 仍存在时，从 sq_mcp_server_version 关联回填缺失的 mcp_server_id
DO $$
BEGIN
    IF EXISTS (SELECT 1
               FROM information_schema.columns
               WHERE table_schema = 'squad_chat'
                 AND table_name = 'sq_tool_version'
                 AND column_name = 'mcp_server_version_id') THEN
        UPDATE squad_chat.sq_tool_version tv
        SET mcp_server_id = mv.mcp_server_id
        FROM squad_chat.sq_mcp_server_version mv
        WHERE tv.mcp_server_version_id = mv.mcp_server_version_id
          AND tv.mcp_server_id IS NULL;
    END IF;
END
$$;

-- 1.2 重建实现方式校验约束（MCP 分支要求 mcp_server_id 非空）
ALTER TABLE squad_chat.sq_tool_version
    DROP CONSTRAINT IF EXISTS ck_tool_version_implementation;

ALTER TABLE squad_chat.sq_tool_version
    ADD CONSTRAINT ck_tool_version_implementation CHECK (
        (tool_type = 'BUILTIN' AND mcp_server_id IS NULL AND remote_tool_name IS NULL AND http_spec IS NULL)
        OR (tool_type = 'HTTP' AND implementation_key IS NULL AND mcp_server_id IS NULL AND remote_tool_name IS NULL)
        OR (tool_type = 'MCP' AND implementation_key IS NULL AND http_spec IS NULL)
    );

-- 1.3 删除旧的 MCP 版本外键与旧列（配置态改为按 mcp_server_id 关联最新 MCP 版本）
ALTER TABLE squad_chat.sq_tool_version
    DROP CONSTRAINT IF EXISTS sq_tool_version_mcp_server_version_id_fkey;

ALTER TABLE squad_chat.sq_tool_version
    DROP COLUMN IF EXISTS mcp_server_version_id;

-- 1.4 对齐基线的 MCP 反查索引
CREATE INDEX IF NOT EXISTS idx_tool_version_mcp_server
    ON squad_chat.sq_tool_version (mcp_server_id)
    WHERE mcp_server_id IS NOT NULL;

-- ----------------------------------------------------------------------------
-- 2. sq_agent_version_tool：回填 tool_id，收紧非空，删除旧版本外键列并重建唯一约束/索引
-- ----------------------------------------------------------------------------

-- 2.1 旧列 tool_version_id 仍存在时，从 sq_tool_version 关联回填缺失的 tool_id
DO $$
BEGIN
    IF EXISTS (SELECT 1
               FROM information_schema.columns
               WHERE table_schema = 'squad_chat'
                 AND table_name = 'sq_agent_version_tool'
                 AND column_name = 'tool_version_id') THEN
        UPDATE squad_chat.sq_agent_version_tool binding
        SET tool_id = tv.tool_id
        FROM squad_chat.sq_tool_version tv
        WHERE binding.tool_version_id = tv.tool_version_id
          AND binding.tool_id IS NULL;
    END IF;
END
$$;

-- 2.2 回填完成后收紧非空（存在无法回填的行时此处失败并整体回滚）
ALTER TABLE squad_chat.sq_agent_version_tool
    ALTER COLUMN tool_id SET NOT NULL;

-- 2.3 删除旧唯一约束（原按 tool_version_id）、旧版本外键、旧反查索引与旧列
ALTER TABLE squad_chat.sq_agent_version_tool
    DROP CONSTRAINT IF EXISTS uk_agent_version_tool;

ALTER TABLE squad_chat.sq_agent_version_tool
    DROP CONSTRAINT IF EXISTS sq_agent_version_tool_tool_version_id_fkey;

DROP INDEX IF EXISTS squad_chat.idx_agent_version_tool_reverse;

ALTER TABLE squad_chat.sq_agent_version_tool
    DROP COLUMN IF EXISTS tool_version_id;

-- 2.4 按基线重建唯一约束与反查索引
ALTER TABLE squad_chat.sq_agent_version_tool
    ADD CONSTRAINT uk_agent_version_tool UNIQUE (agent_version_id, tool_id);

CREATE INDEX IF NOT EXISTS idx_agent_version_tool_reverse
    ON squad_chat.sq_agent_version_tool (tool_id);

-- ----------------------------------------------------------------------------
-- 3. sq_agent_version_subagent：回填 subagent_id，收紧非空，删除旧版本外键列并重建唯一约束/索引
--    基线精确名称：uk_agent_version_subagent (master_version_id, subagent_id)、
--    uk_agent_version_delegation (master_version_id, delegation_name)、
--    idx_agent_version_subagent_reverse (subagent_id)
-- ----------------------------------------------------------------------------

-- 3.1 旧列 subagent_version_id 仍存在时，从 sq_agent_version 关联回填缺失的 subagent_id
DO $$
BEGIN
    IF EXISTS (SELECT 1
               FROM information_schema.columns
               WHERE table_schema = 'squad_chat'
                 AND table_name = 'sq_agent_version_subagent'
                 AND column_name = 'subagent_version_id') THEN
        UPDATE squad_chat.sq_agent_version_subagent delegation
        SET subagent_id = av.agent_id
        FROM squad_chat.sq_agent_version av
        WHERE delegation.subagent_version_id = av.agent_version_id
          AND delegation.subagent_id IS NULL;
    END IF;
END
$$;

-- 3.2 回填完成后收紧非空（存在无法回填的行时此处失败并整体回滚）
ALTER TABLE squad_chat.sq_agent_version_subagent
    ALTER COLUMN subagent_id SET NOT NULL;

-- 3.3 删除旧的自委派校验约束（基线已移除，由服务层校验）、旧版本外键、旧反查索引与旧列
ALTER TABLE squad_chat.sq_agent_version_subagent
    DROP CONSTRAINT IF EXISTS ck_agent_version_delegation_self;

ALTER TABLE squad_chat.sq_agent_version_subagent
    DROP CONSTRAINT IF EXISTS sq_agent_version_subagent_subagent_version_id_fkey;

DROP INDEX IF EXISTS squad_chat.idx_agent_version_subagent_reverse;

ALTER TABLE squad_chat.sq_agent_version_subagent
    DROP COLUMN IF EXISTS subagent_version_id;

-- 3.4 按基线重建唯一约束（先删后建保证幂等）与反查索引
ALTER TABLE squad_chat.sq_agent_version_subagent
    DROP CONSTRAINT IF EXISTS uk_agent_version_subagent;

ALTER TABLE squad_chat.sq_agent_version_subagent
    ADD CONSTRAINT uk_agent_version_subagent UNIQUE (master_version_id, subagent_id);

ALTER TABLE squad_chat.sq_agent_version_subagent
    DROP CONSTRAINT IF EXISTS uk_agent_version_delegation;

ALTER TABLE squad_chat.sq_agent_version_subagent
    ADD CONSTRAINT uk_agent_version_delegation UNIQUE (master_version_id, delegation_name);

CREATE INDEX IF NOT EXISTS idx_agent_version_subagent_reverse
    ON squad_chat.sq_agent_version_subagent (subagent_id);

COMMIT;