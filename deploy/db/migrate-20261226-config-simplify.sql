-- 配置版本体系减半存量库原地迁移脚本（幂等）
-- 1) 将 sq_cfg_mcp_server_version 最新版本字段回填到 sq_cfg_mcp_server 后删表
-- 2) 将 sq_cfg_tool_version 最新版本字段回填到 sq_cfg_tool 后删表
-- 3) 将 sq_cfg_agent_version 最新版本字段回填到 sq_cfg_agent，将 sq_cfg_agent_version_binding 迁入 sq_cfg_agent_binding 后删表
-- 4) 给 sq_cfg_agent_release 新增 snapshot_json 列并移除 master_version_id 与 sq_cfg_agent_release_item 表

BEGIN;

-- 1. MCP 主表合入配置字段
ALTER TABLE squad.sq_cfg_mcp_server DROP CONSTRAINT IF EXISTS fk_mcp_server_latest_version;
ALTER TABLE squad.sq_cfg_mcp_server
    ADD COLUMN IF NOT EXISTS readiness VARCHAR(16) NOT NULL DEFAULT 'INCOMPLETE' CHECK (readiness IN ('READY', 'INCOMPLETE')),
    ADD COLUMN IF NOT EXISTS transport_type VARCHAR(24) CHECK (transport_type IS NULL OR transport_type IN ('STREAMABLE_HTTP', 'SSE')),
    ADD COLUMN IF NOT EXISTS endpoint VARCHAR(2048) NOT NULL DEFAULT '',
    ADD COLUMN IF NOT EXISTS credential_ref VARCHAR(255),
    ADD COLUMN IF NOT EXISTS request_headers JSONB NOT NULL DEFAULT '[]'::jsonb CHECK (jsonb_typeof(request_headers) = 'array'),
    ADD COLUMN IF NOT EXISTS timeout_ms INTEGER NOT NULL DEFAULT 30000 CHECK (timeout_ms BETWEEN 1000 AND 120000);

DO $$
BEGIN
    IF EXISTS (SELECT 1 FROM information_schema.tables WHERE table_schema = 'squad' AND table_name = 'sq_cfg_mcp_server_version') THEN
        UPDATE squad.sq_cfg_mcp_server m
        SET readiness = v.readiness,
            transport_type = v.transport_type,
            endpoint = v.endpoint,
            credential_ref = v.credential_ref,
            request_headers = v.request_headers,
            timeout_ms = v.timeout_ms
        FROM squad.sq_cfg_mcp_server_version v
        WHERE m.latest_version_id = v.mcp_server_version_id;
    END IF;
END $$;

ALTER TABLE squad.sq_cfg_mcp_server DROP COLUMN IF EXISTS latest_version_id;
ALTER TABLE squad.sq_cfg_mcp_server DROP COLUMN IF EXISTS latest_version_no;
ALTER TABLE squad.sq_cfg_mcp_server DROP COLUMN IF EXISTS latest_readiness;

-- 2. Tool 主表合入配置字段
ALTER TABLE squad.sq_cfg_tool DROP CONSTRAINT IF EXISTS fk_tool_latest_version;
ALTER TABLE squad.sq_cfg_tool
    ADD COLUMN IF NOT EXISTS readiness VARCHAR(16) NOT NULL DEFAULT 'INCOMPLETE' CHECK (readiness IN ('READY', 'INCOMPLETE')),
    ADD COLUMN IF NOT EXISTS exposed_name VARCHAR(64) NOT NULL DEFAULT '' CHECK (exposed_name = '' OR exposed_name ~ '^[a-zA-Z0-9_-]+$'),
    ADD COLUMN IF NOT EXISTS description TEXT NOT NULL DEFAULT '',
    ADD COLUMN IF NOT EXISTS input_schema JSONB NOT NULL DEFAULT '{"type": "object", "properties": {}}'::jsonb CHECK (jsonb_typeof(input_schema) = 'object'),
    ADD COLUMN IF NOT EXISTS read_only BOOLEAN NOT NULL DEFAULT TRUE,
    ADD COLUMN IF NOT EXISTS implementation_key VARCHAR(160),
    ADD COLUMN IF NOT EXISTS mcp_server_id BIGINT REFERENCES squad.sq_cfg_mcp_server (mcp_server_id),
    ADD COLUMN IF NOT EXISTS remote_tool_name VARCHAR(255),
    ADD COLUMN IF NOT EXISTS http_spec JSONB CHECK (http_spec IS NULL OR jsonb_typeof(http_spec) = 'object');

DO $$
BEGIN
    IF EXISTS (SELECT 1 FROM information_schema.tables WHERE table_schema = 'squad' AND table_name = 'sq_cfg_tool_version') THEN
        UPDATE squad.sq_cfg_tool t
        SET readiness = v.readiness,
            exposed_name = v.exposed_name,
            description = v.description,
            input_schema = v.input_schema,
            read_only = v.read_only,
            implementation_key = v.implementation_key,
            mcp_server_id = v.mcp_server_id,
            remote_tool_name = v.remote_tool_name,
            http_spec = v.http_spec
        FROM squad.sq_cfg_tool_version v
        WHERE t.latest_version_id = v.tool_version_id;
    END IF;
END $$;

ALTER TABLE squad.sq_cfg_tool DROP COLUMN IF EXISTS latest_version_id;
ALTER TABLE squad.sq_cfg_tool DROP COLUMN IF EXISTS latest_version_no;
ALTER TABLE squad.sq_cfg_tool DROP COLUMN IF EXISTS latest_readiness;

CREATE INDEX IF NOT EXISTS idx_tool_mcp_server
    ON squad.sq_cfg_tool (mcp_server_id)
    WHERE mcp_server_id IS NOT NULL AND deleted_at IS NULL;

-- 3. Agent 主表合入配置字段 & 新建 sq_cfg_agent_binding
ALTER TABLE squad.sq_cfg_agent DROP CONSTRAINT IF EXISTS fk_agent_latest_version;
ALTER TABLE squad.sq_cfg_agent
    ADD COLUMN IF NOT EXISTS readiness VARCHAR(16) NOT NULL DEFAULT 'INCOMPLETE' CHECK (readiness IN ('READY', 'INCOMPLETE')),
    ADD COLUMN IF NOT EXISTS description VARCHAR(500) NOT NULL DEFAULT '',
    ADD COLUMN IF NOT EXISTS prompt_sections JSONB NOT NULL DEFAULT '{}'::jsonb CHECK (jsonb_typeof(prompt_sections) = 'object'),
    ADD COLUMN IF NOT EXISTS system_prompt TEXT NOT NULL DEFAULT '',
    ADD COLUMN IF NOT EXISTS max_iters INTEGER CHECK (max_iters IS NULL OR max_iters > 0),
    ADD COLUMN IF NOT EXISTS model_id BIGINT REFERENCES squad.sq_cfg_model (model_id);

CREATE TABLE IF NOT EXISTS squad.sq_cfg_agent_binding
(
    id                BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    tenant_id         BIGINT         NOT NULL DEFAULT 100001,
    agent_id          BIGINT         NOT NULL REFERENCES squad.sq_cfg_agent (agent_id),
    target_type       VARCHAR(24)    NOT NULL CHECK (target_type IN ('TOOL', 'SUB_AGENT', 'SKILL', 'KNOWLEDGE')),
    target_id         BIGINT         NOT NULL CHECK (target_id > 0),
    binding_name      VARCHAR(80)    CHECK (binding_name IS NULL OR binding_name ~ '^[a-zA-Z0-9_-]+$'),
    binding_meta      JSONB          NOT NULL DEFAULT '{}'::jsonb CHECK (jsonb_typeof(binding_meta) = 'object'),
    sort_no           INTEGER        NOT NULL DEFAULT 0,
    creator_id        BIGINT         NOT NULL DEFAULT 0,
    creator_name      VARCHAR(50)    NOT NULL DEFAULT '',
    create_time       TIMESTAMPTZ(3) NOT NULL DEFAULT CURRENT_TIMESTAMP,
    last_updater_id   BIGINT         NOT NULL DEFAULT 0,
    last_updater_name VARCHAR(50)    NOT NULL DEFAULT '',
    last_update_time  TIMESTAMPTZ(3) NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT uk_agent_binding UNIQUE (agent_id, target_type, target_id)
);

CREATE INDEX IF NOT EXISTS idx_agent_binding_target
    ON squad.sq_cfg_agent_binding (target_type, target_id);

DO $$
BEGIN
    IF EXISTS (SELECT 1 FROM information_schema.tables WHERE table_schema = 'squad' AND table_name = 'sq_cfg_agent_version') THEN
        UPDATE squad.sq_cfg_agent a
        SET readiness = v.readiness,
            description = v.description,
            prompt_sections = v.prompt_sections,
            system_prompt = v.system_prompt,
            max_iters = v.max_iters,
            model_id = v.model_id
        FROM squad.sq_cfg_agent_version v
        WHERE a.latest_version_id = v.agent_version_id;
    END IF;

    IF EXISTS (SELECT 1 FROM information_schema.tables WHERE table_schema = 'squad' AND table_name = 'sq_cfg_agent_version_binding') THEN
        INSERT INTO squad.sq_cfg_agent_binding (tenant_id, agent_id, target_type, target_id, binding_name, binding_meta, sort_no, creator_id, last_updater_id)
        SELECT b.tenant_id, a.agent_id, b.target_type, b.target_id, b.binding_name, b.binding_meta, b.sort_no, b.creator_id, b.last_updater_id
        FROM squad.sq_cfg_agent_version_binding b
        JOIN squad.sq_cfg_agent a ON a.latest_version_id = b.agent_version_id
        ON CONFLICT (agent_id, target_type, target_id) DO NOTHING;
    END IF;
END $$;

ALTER TABLE squad.sq_cfg_agent DROP COLUMN IF EXISTS latest_version_id;
ALTER TABLE squad.sq_cfg_agent DROP COLUMN IF EXISTS latest_version_no;
ALTER TABLE squad.sq_cfg_agent DROP COLUMN IF EXISTS latest_readiness;

-- 4. Master 发布快照表改用单列 snapshot_json（历史 release 需重新发布以生成完整 JSONB 快照）
ALTER TABLE squad.sq_cfg_agent_release
    ADD COLUMN IF NOT EXISTS snapshot_json JSONB NOT NULL DEFAULT '{}'::jsonb CHECK (jsonb_typeof(snapshot_json) = 'object');
ALTER TABLE squad.sq_cfg_agent_release DROP COLUMN IF EXISTS master_version_id;
-- 回填存量发布快照的 Master 配置，避免升级后已有 release 的 snapshot_json 为空对象
UPDATE squad.sq_cfg_agent_release r
SET snapshot_json = jsonb_build_object(
    'master', jsonb_build_object(
        'agentId', a.agent_id,
        'agentCode', a.agent_code,
        'agentName', COALESCE(NULLIF(r.master_name, ''), a.agent_name),
        'displayAlias', COALESCE(NULLIF(r.master_display_alias, ''), a.display_alias),
        'description', a.description,
        'promptSections', a.prompt_sections,
        'systemPrompt', a.system_prompt,
        'maxIters', a.max_iters,
        'modelId', COALESCE(r.model_id, a.model_id)
    ),
    'subagents', '[]'::jsonb,
    'tools', '[]'::jsonb,
    'skills', '[]'::jsonb
)
FROM squad.sq_cfg_agent a
WHERE r.master_agent_id = a.agent_id
  AND (r.snapshot_json IS NULL OR r.snapshot_json = '{}'::jsonb);

ALTER TABLE squad.sq_cfg_agent_release DROP COLUMN IF EXISTS model_snapshot;

-- 5. 删除 5 张冗余中间版本/明细表
DROP TABLE IF EXISTS squad.sq_cfg_agent_release_item;
DROP TABLE IF EXISTS squad.sq_cfg_agent_version_binding;
DROP TABLE IF EXISTS squad.sq_cfg_agent_version;
DROP TABLE IF EXISTS squad.sq_cfg_tool_version;
DROP TABLE IF EXISTS squad.sq_cfg_mcp_server_version;

COMMIT;
