-- =============================================================================
-- 一级模型配置增量脚本（本地开发库应用，保留现有数据）
-- 用途：
--   1. 在 squad_chat 新增 sq_model_config 表，并在 Agent 版本/发布快照表增加模型关联字段
--   2. 在 squad_user 新增「模型」菜单、三项功能权限、接口路由规则并推进授权版本
-- 执行方式：
--   docker exec -i squad-postgres psql -v ON_ERROR_STOP=1 -U squad -d agent_squad < deploy/db/local-add-model-config.sql
-- =============================================================================

BEGIN;

-- 1. squad_chat：一级模型配置表
CREATE TABLE IF NOT EXISTS squad_chat.sq_model_config
(
    id                BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    model_id          BIGINT         NOT NULL UNIQUE CHECK (model_id > 0),
    model_code        VARCHAR(40)    NOT NULL UNIQUE,
    model_name        VARCHAR(120)   NOT NULL,
    description       VARCHAR(500)   NOT NULL DEFAULT '',
    provider          VARCHAR(32)    NOT NULL CHECK (provider IN (
        'LM_STUDIO', 'OPENAI_COMPATIBLE', 'DEEPSEEK', 'DASHSCOPE', 'OLLAMA', 'ZHIPU', 'MOONSHOT'
    )),
    base_url          VARCHAR(2048)  NOT NULL DEFAULT '',
    model_identifier  VARCHAR(160)   NOT NULL DEFAULT '',
    api_key           VARCHAR(512)   NOT NULL DEFAULT '',
    temperature       NUMERIC(4, 2)  CHECK (temperature IS NULL OR (temperature >= 0 AND temperature <= 2)),
    max_tokens        INTEGER        CHECK (max_tokens IS NULL OR (max_tokens >= 1 AND max_tokens <= 262144)),
    timeout_seconds   INTEGER        NOT NULL DEFAULT 60 CHECK (timeout_seconds BETWEEN 5 AND 600),
    enable_thinking   BOOLEAN        NOT NULL DEFAULT FALSE,
    is_default        BOOLEAN        NOT NULL DEFAULT FALSE,
    status            VARCHAR(16)    NOT NULL DEFAULT 'ENABLED' CHECK (status IN ('ENABLED', 'DISABLED')),
    readiness         VARCHAR(16)    NOT NULL DEFAULT 'INCOMPLETE' CHECK (readiness IN ('READY', 'INCOMPLETE')),
    revision          BIGINT         NOT NULL DEFAULT 0 CHECK (revision >= 0),
    creator_id        BIGINT         NOT NULL DEFAULT 0,
    creator_name      VARCHAR(50)    NOT NULL DEFAULT '',
    create_time       TIMESTAMPTZ(3) NOT NULL DEFAULT CURRENT_TIMESTAMP,
    last_updater_id   BIGINT         NOT NULL DEFAULT 0,
    last_updater_name VARCHAR(50)    NOT NULL DEFAULT '',
    last_update_time  TIMESTAMPTZ(3) NOT NULL DEFAULT CURRENT_TIMESTAMP,
    deleted_at        TIMESTAMPTZ(3)
);

COMMENT ON TABLE squad_chat.sq_model_config IS '一级模型配置';
COMMENT ON COLUMN squad_chat.sq_model_config.id IS '内部存储主键';
COMMENT ON COLUMN squad_chat.sq_model_config.model_id IS '模型业务ID';
COMMENT ON COLUMN squad_chat.sq_model_config.model_code IS '系统自动生成的模型编码';
COMMENT ON COLUMN squad_chat.sq_model_config.model_name IS '后台展示名称';
COMMENT ON COLUMN squad_chat.sq_model_config.description IS '模型用途说明';
COMMENT ON COLUMN squad_chat.sq_model_config.provider IS '模型供应商枚举';
COMMENT ON COLUMN squad_chat.sq_model_config.base_url IS 'OpenAI 兼容接口地址';
COMMENT ON COLUMN squad_chat.sq_model_config.model_identifier IS '上游真实模型标识';
COMMENT ON COLUMN squad_chat.sq_model_config.api_key IS '模型访问密钥（接口回显脱敏）';
COMMENT ON COLUMN squad_chat.sq_model_config.temperature IS '采样温度，为空时使用模型默认值';
COMMENT ON COLUMN squad_chat.sq_model_config.max_tokens IS '单次最大输出 Token 数，为空时不限';
COMMENT ON COLUMN squad_chat.sq_model_config.timeout_seconds IS '请求超时秒数';
COMMENT ON COLUMN squad_chat.sq_model_config.enable_thinking IS '是否开启深度思考模式';
COMMENT ON COLUMN squad_chat.sq_model_config.is_default IS '是否为平台默认模型';
COMMENT ON COLUMN squad_chat.sq_model_config.status IS '目录状态 ENABLED启用 DISABLED停用';
COMMENT ON COLUMN squad_chat.sq_model_config.readiness IS '就绪状态 READY就绪 INCOMPLETE未就绪';
COMMENT ON COLUMN squad_chat.sq_model_config.revision IS '编辑乐观锁修订号';
COMMENT ON COLUMN squad_chat.sq_model_config.creator_id IS '创建人业务ID';
COMMENT ON COLUMN squad_chat.sq_model_config.creator_name IS '创建人名称';
COMMENT ON COLUMN squad_chat.sq_model_config.create_time IS '创建时间';
COMMENT ON COLUMN squad_chat.sq_model_config.last_updater_id IS '最后更新人业务ID';
COMMENT ON COLUMN squad_chat.sq_model_config.last_updater_name IS '最后更新人名称';
COMMENT ON COLUMN squad_chat.sq_model_config.last_update_time IS '最后更新时间';
COMMENT ON COLUMN squad_chat.sq_model_config.deleted_at IS '逻辑删除时间，为空表示未删除';

CREATE UNIQUE INDEX IF NOT EXISTS uk_model_config_default
    ON squad_chat.sq_model_config (is_default)
    WHERE is_default = TRUE AND deleted_at IS NULL;

CREATE INDEX IF NOT EXISTS idx_model_config_list
    ON squad_chat.sq_model_config (deleted_at, is_default DESC, last_update_time DESC);

-- 2. squad_chat：Agent 版本与发布快照关联模型
ALTER TABLE squad_chat.sq_agent_version
    ADD COLUMN IF NOT EXISTS model_id BIGINT REFERENCES squad_chat.sq_model_config (model_id);
COMMENT ON COLUMN squad_chat.sq_agent_version.model_id IS '指定模型业务ID，为空时沿用平台默认模型';

ALTER TABLE squad_chat.sq_agent_release
    ADD COLUMN IF NOT EXISTS model_id BIGINT,
    ADD COLUMN IF NOT EXISTS model_snapshot JSONB;
COMMENT ON COLUMN squad_chat.sq_agent_release.model_id IS '发布定格时选用的模型业务ID';
COMMENT ON COLUMN squad_chat.sq_agent_release.model_snapshot IS '发布定格时的模型配置快照';

ALTER TABLE squad_chat.sq_agent_release_subagent
    ADD COLUMN IF NOT EXISTS model_id BIGINT,
    ADD COLUMN IF NOT EXISTS model_snapshot JSONB;
COMMENT ON COLUMN squad_chat.sq_agent_release_subagent.model_id IS '发布定格时子Agent选用的模型业务ID';
COMMENT ON COLUMN squad_chat.sq_agent_release_subagent.model_snapshot IS '发布定格时子Agent的模型配置快照';

-- 3. squad_user：新增「模型」菜单、权限与路由规则
INSERT INTO squad_user.sq_menu (menu_id, parent_menu_id, code, name, type, route_name, route_path, sort_order)
VALUES ('menu-agent-model', 'menu-agent-management', 'agent-model', '模型', 'PAGE',
        'management-models', '/management/models', 40)
ON CONFLICT (menu_id) DO NOTHING;

INSERT INTO squad_user.sq_permission (code, name, module, description, menu_id, sort_order)
VALUES ('management:model:query',   '查询模型', 'agents', '查看模型列表、详情与默认模型状态', 'menu-agent-model', 1),
       ('management:model:edit',    '编辑模型', 'agents', '新增模型、维护配置与连通性测试',   'menu-agent-model', 2),
       ('management:model:publish', '管理模型', 'agents', '启用、停用、删除与设为默认模型',   'menu-agent-model', 3)
ON CONFLICT (code) DO NOTHING;

INSERT INTO squad_user.sq_role_menu (role_id, menu_id, stage)
SELECT 'role-platform-admin', 'menu-agent-model', s.stage
FROM (VALUES ('DRAFT'), ('APPLIED')) AS s(stage)
ON CONFLICT DO NOTHING;

INSERT INTO squad_user.sq_role_permission (role_id, permission_code, stage)
SELECT 'role-platform-admin', p.code, s.stage
FROM squad_user.sq_permission p
CROSS JOIN (VALUES ('DRAFT'), ('APPLIED')) AS s(stage)
WHERE p.menu_id = 'menu-agent-model'
ON CONFLICT DO NOTHING;

INSERT INTO squad_user.sq_permission_route (permission_code, http_method, path_pattern, sort_order)
VALUES ('management:model:query',   'GET',  '/models',                                                    20),
       ('management:model:edit',    'POST', '/models',                                                    21),
       ('management:model:edit',    'POST', '/models/probe',                                              22),
       ('management:model:query',   'GET',  '/models/[1-9][0-9]{0,18}',                                   23),
       ('management:model:edit',    'PUT',  '/models/[1-9][0-9]{0,18}',                                   24),
       ('management:model:publish', 'POST', '/models/[1-9][0-9]{0,18}/(enable|disable|delete|set-default)', 25)
ON CONFLICT (http_method, path_pattern) DO NOTHING;

-- 扩展 Agent 候选查询路由以包含 model-options
UPDATE squad_user.sq_permission_route
SET path_pattern = '/agents/(tool-options|subagent-options|model-options)',
    last_update_time = CURRENT_TIMESTAMP
WHERE http_method = 'GET'
  AND path_pattern = '/agents/(tool-options|subagent-options)';

-- 推进授权变更版本，使已登录会话自动刷新菜单与权限
UPDATE squad_user.sq_rbac_revision
SET version = version + 1,
    last_update_time = CURRENT_TIMESTAMP
WHERE code = 'authorization';

COMMIT;
