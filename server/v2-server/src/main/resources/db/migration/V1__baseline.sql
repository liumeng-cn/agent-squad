CREATE SCHEMA IF NOT EXISTS squad_chat;

CREATE TABLE squad_chat.sq_chat_conv
(
    id                  BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    tenant_id           BIGINT         NOT NULL DEFAULT 100001,
    conv_id             VARCHAR(64)    NOT NULL CHECK (conv_id ~ '^[a-zA-Z0-9-]{1,64}$'),
    session_id          VARCHAR(64)    NOT NULL,
    user_id             BIGINT         NOT NULL,
    agent_definition_id VARCHAR(80)    NOT NULL,
    title               VARCHAR(120)   NOT NULL DEFAULT '新对话',
    title_source        VARCHAR(16)    NOT NULL DEFAULT 'AUTO',
    version             BIGINT         NOT NULL DEFAULT 0 CHECK (version >= 0),
    remark              TEXT,
    archived_at         TIMESTAMPTZ(3),
    deleted_at          TIMESTAMPTZ(3),
    creator_id          BIGINT         NOT NULL DEFAULT 0,
    creator_name        VARCHAR(50)    NOT NULL DEFAULT '',
    create_time         TIMESTAMPTZ(3) NOT NULL DEFAULT CURRENT_TIMESTAMP,
    last_updater_id     BIGINT         NOT NULL DEFAULT 0,
    last_updater_name   VARCHAR(50)    NOT NULL DEFAULT '',
    last_update_time    TIMESTAMPTZ(3) NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT uk_chat_conv_user_conversation UNIQUE (user_id, conv_id),
    CONSTRAINT uk_chat_conv_native_session UNIQUE (user_id, agent_definition_id, session_id)
);

CREATE INDEX idx_chat_conv_user_created
    ON squad_chat.sq_chat_conv (user_id, create_time DESC, id DESC);

COMMENT ON TABLE squad_chat.sq_chat_conv IS '用户聊天会话目录';
COMMENT ON COLUMN squad_chat.sq_chat_conv.id IS '内部存储主键';
COMMENT ON COLUMN squad_chat.sq_chat_conv.conv_id IS '业务对话ID';
COMMENT ON COLUMN squad_chat.sq_chat_conv.session_id IS '原生会话ID';
COMMENT ON COLUMN squad_chat.sq_chat_conv.user_id IS '归属用户ID';
COMMENT ON COLUMN squad_chat.sq_chat_conv.title IS '展示标题';
COMMENT ON COLUMN squad_chat.sq_chat_conv.title_source IS '标题来源 AUTO自动生成 MANUAL用户命名';
COMMENT ON COLUMN squad_chat.sq_chat_conv.version IS '标题编辑版本';
COMMENT ON COLUMN squad_chat.sq_chat_conv.remark IS '对话备注';
COMMENT ON COLUMN squad_chat.sq_chat_conv.archived_at IS '归档时间，未归档为空';
COMMENT ON COLUMN squad_chat.sq_chat_conv.deleted_at IS '删除时间，未删除为空';
COMMENT ON COLUMN squad_chat.sq_chat_conv.creator_id IS '创建人ID';
COMMENT ON COLUMN squad_chat.sq_chat_conv.creator_name IS '创建人姓名';
COMMENT ON COLUMN squad_chat.sq_chat_conv.create_time IS '创建时间';
COMMENT ON COLUMN squad_chat.sq_chat_conv.last_updater_id IS '最后更新人ID';
COMMENT ON COLUMN squad_chat.sq_chat_conv.last_updater_name IS '最后更新人姓名';
COMMENT ON COLUMN squad_chat.sq_chat_conv.last_update_time IS '最后更新时间';

-- AgentScope v2.1.0-BETA1 PostgreSQL 方言（5451c73）
CREATE TABLE squad_chat.agentscope_store
(
    namespace_path VARCHAR(2048) NOT NULL,
    item_key       VARCHAR(255)  NOT NULL,
    value_json     TEXT          NOT NULL,
    version        BIGINT        NOT NULL,
    updated_at     BIGINT        NOT NULL,
    PRIMARY KEY (namespace_path, item_key)
);

CREATE INDEX agentscope_store_namespace_idx
    ON squad_chat.agentscope_store (namespace_path);

CREATE TABLE squad_chat.agentscope_sessions
(
    session_id VARCHAR(255) NOT NULL,
    state_key  VARCHAR(255) NOT NULL,
    item_index INTEGER      NOT NULL DEFAULT 0,
    state_data TEXT         NOT NULL,
    version    BIGINT       NOT NULL DEFAULT 0,
    created_at TIMESTAMP             DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP             DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (session_id, state_key, item_index)
);

CREATE INDEX agentscope_sessions_session_idx
    ON squad_chat.agentscope_sessions (session_id);

CREATE TABLE squad_chat.agentscope_snapshots
(
    snapshot_id VARCHAR(512) NOT NULL PRIMARY KEY,
    data        BYTEA        NOT NULL,
    created_at  TIMESTAMP DEFAULT CURRENT_TIMESTAMP
);

COMMENT ON TABLE squad_chat.agentscope_store IS 'SDK分布式键值存储';
COMMENT ON COLUMN squad_chat.agentscope_store.namespace_path IS '命名空间路径';
COMMENT ON COLUMN squad_chat.agentscope_store.item_key IS '条目键';
COMMENT ON COLUMN squad_chat.agentscope_store.value_json IS 'SDK序列化载荷';
COMMENT ON COLUMN squad_chat.agentscope_store.version IS '条目版本';
COMMENT ON COLUMN squad_chat.agentscope_store.updated_at IS '更新时间戳';

COMMENT ON TABLE squad_chat.agentscope_sessions IS 'SDK会话状态存储';
COMMENT ON COLUMN squad_chat.agentscope_sessions.session_id IS 'SDK会话标识';
COMMENT ON COLUMN squad_chat.agentscope_sessions.state_key IS '状态键';
COMMENT ON COLUMN squad_chat.agentscope_sessions.item_index IS '状态项序号';
COMMENT ON COLUMN squad_chat.agentscope_sessions.state_data IS 'SDK序列化状态';
COMMENT ON COLUMN squad_chat.agentscope_sessions.version IS '状态版本';
COMMENT ON COLUMN squad_chat.agentscope_sessions.created_at IS '创建时间';
COMMENT ON COLUMN squad_chat.agentscope_sessions.updated_at IS '更新时间';

COMMENT ON TABLE squad_chat.agentscope_snapshots IS 'SDK快照存储';
COMMENT ON COLUMN squad_chat.agentscope_snapshots.snapshot_id IS '快照标识';
COMMENT ON COLUMN squad_chat.agentscope_snapshots.data IS '快照二进制数据';
COMMENT ON COLUMN squad_chat.agentscope_snapshots.created_at IS '创建时间';


COMMENT ON COLUMN squad_chat.sq_chat_conv.agent_definition_id IS '绑定的逻辑Agent标识';

-- Agent 配置版本与 Master 发布定格模型。
-- MCP / Tool / Sub / Master 每次保存新增不可变配置版本；仅 Master 可发布，发布时定格完整依赖版本图。
CREATE TABLE squad_chat.sq_mcp_server
(
    id                BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    tenant_id         BIGINT         NOT NULL DEFAULT 100001,
    mcp_server_id     BIGINT         NOT NULL UNIQUE CHECK (mcp_server_id > 0),
    server_code       VARCHAR(80)    NOT NULL UNIQUE CHECK (server_code ~ '^[a-zA-Z0-9_-]+$'),
    server_name       VARCHAR(120)   NOT NULL,
    description       VARCHAR(500)   NOT NULL DEFAULT '',
    status            VARCHAR(16)    NOT NULL DEFAULT 'ENABLED' CHECK (status IN ('ENABLED', 'DISABLED')),
    latest_version_id BIGINT,
    latest_version_no INTEGER        NOT NULL DEFAULT 0 CHECK (latest_version_no >= 0),
    latest_readiness  VARCHAR(16)    NOT NULL DEFAULT 'INCOMPLETE' CHECK (latest_readiness IN ('READY', 'INCOMPLETE')),
    revision          BIGINT         NOT NULL DEFAULT 0 CHECK (revision >= 0),
    deleted_at        TIMESTAMPTZ(3),
    creator_id        BIGINT         NOT NULL DEFAULT 0,
    creator_name      VARCHAR(50)    NOT NULL DEFAULT '',
    create_time       TIMESTAMPTZ(3) NOT NULL DEFAULT CURRENT_TIMESTAMP,
    last_updater_id   BIGINT         NOT NULL DEFAULT 0,
    last_updater_name VARCHAR(50)    NOT NULL DEFAULT '',
    last_update_time  TIMESTAMPTZ(3) NOT NULL DEFAULT CURRENT_TIMESTAMP
);

COMMENT ON TABLE squad_chat.sq_mcp_server IS 'MCP 服务目录';
COMMENT ON COLUMN squad_chat.sq_mcp_server.id IS '内部存储主键';
COMMENT ON COLUMN squad_chat.sq_mcp_server.mcp_server_id IS 'MCP 服务业务ID';
COMMENT ON COLUMN squad_chat.sq_mcp_server.server_code IS '系统自动生成的 MCP 服务编码';
COMMENT ON COLUMN squad_chat.sq_mcp_server.server_name IS '后台展示名称';
COMMENT ON COLUMN squad_chat.sq_mcp_server.description IS '服务用途说明';
COMMENT ON COLUMN squad_chat.sq_mcp_server.status IS '启停状态';
COMMENT ON COLUMN squad_chat.sq_mcp_server.latest_version_id IS '最新配置版本ID';
COMMENT ON COLUMN squad_chat.sq_mcp_server.latest_version_no IS '最新配置版本号';
COMMENT ON COLUMN squad_chat.sq_mcp_server.latest_readiness IS '最新配置版本就绪状态';
COMMENT ON COLUMN squad_chat.sq_mcp_server.revision IS '目录并发修订号';
COMMENT ON COLUMN squad_chat.sq_mcp_server.deleted_at IS '逻辑删除时间，未删除为空';
COMMENT ON COLUMN squad_chat.sq_mcp_server.creator_id IS '创建人ID';
COMMENT ON COLUMN squad_chat.sq_mcp_server.creator_name IS '创建人姓名';
COMMENT ON COLUMN squad_chat.sq_mcp_server.create_time IS '创建时间';
COMMENT ON COLUMN squad_chat.sq_mcp_server.last_updater_id IS '最后更新人ID';
COMMENT ON COLUMN squad_chat.sq_mcp_server.last_updater_name IS '最后更新人姓名';
COMMENT ON COLUMN squad_chat.sq_mcp_server.last_update_time IS '最后更新时间';

CREATE TABLE squad_chat.sq_mcp_server_version
(
    id                    BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    mcp_server_version_id BIGINT         NOT NULL UNIQUE CHECK (mcp_server_version_id > 0),
    mcp_server_id         BIGINT         NOT NULL REFERENCES squad_chat.sq_mcp_server (mcp_server_id),
    version_no            INTEGER        NOT NULL CHECK (version_no > 0),
    readiness             VARCHAR(16)    NOT NULL DEFAULT 'INCOMPLETE' CHECK (readiness IN ('READY', 'INCOMPLETE')),
    transport_type        VARCHAR(24) CHECK (transport_type IS NULL OR transport_type IN ('STREAMABLE_HTTP', 'SSE')),
    endpoint              VARCHAR(2048)  NOT NULL DEFAULT '',
    credential_ref        VARCHAR(255),
    request_headers       JSONB          NOT NULL DEFAULT '[]'::jsonb CHECK (jsonb_typeof(request_headers) = 'array'),
    timeout_ms            INTEGER        NOT NULL DEFAULT 30000 CHECK (timeout_ms BETWEEN 1000 AND 120000),
    creator_id            BIGINT         NOT NULL DEFAULT 0,
    creator_name          VARCHAR(50)    NOT NULL DEFAULT '',
    create_time           TIMESTAMPTZ(3) NOT NULL DEFAULT CURRENT_TIMESTAMP,
    last_updater_id       BIGINT         NOT NULL DEFAULT 0,
    last_updater_name     VARCHAR(50)    NOT NULL DEFAULT '',
    last_update_time      TIMESTAMPTZ(3) NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT uk_mcp_server_version_number UNIQUE (mcp_server_id, version_no),
    CONSTRAINT uk_mcp_server_version_owner UNIQUE (mcp_server_id, mcp_server_version_id)
);

COMMENT ON TABLE squad_chat.sq_mcp_server_version IS 'MCP 配置版本历史';
COMMENT ON COLUMN squad_chat.sq_mcp_server_version.id IS '内部存储主键';
COMMENT ON COLUMN squad_chat.sq_mcp_server_version.mcp_server_version_id IS 'MCP 配置版本业务ID';
COMMENT ON COLUMN squad_chat.sq_mcp_server_version.mcp_server_id IS '所属 MCP 服务业务ID';
COMMENT ON COLUMN squad_chat.sq_mcp_server_version.version_no IS '配置版本号';
COMMENT ON COLUMN squad_chat.sq_mcp_server_version.readiness IS '该版本就绪状态 READY就绪 INCOMPLETE未就绪';
COMMENT ON COLUMN squad_chat.sq_mcp_server_version.transport_type IS '远程 MCP 传输方式';
COMMENT ON COLUMN squad_chat.sq_mcp_server_version.endpoint IS '远程连接地址';
COMMENT ON COLUMN squad_chat.sq_mcp_server_version.credential_ref IS '连接凭据引用名，密钥值不入库';
COMMENT ON COLUMN squad_chat.sq_mcp_server_version.request_headers IS '附加请求头列表，值可引用凭据占位符';
COMMENT ON COLUMN squad_chat.sq_mcp_server_version.timeout_ms IS '连接与调用超时毫秒数';
COMMENT ON COLUMN squad_chat.sq_mcp_server_version.creator_id IS '创建人ID';
COMMENT ON COLUMN squad_chat.sq_mcp_server_version.creator_name IS '创建人姓名';
COMMENT ON COLUMN squad_chat.sq_mcp_server_version.create_time IS '创建时间';
COMMENT ON COLUMN squad_chat.sq_mcp_server_version.last_updater_id IS '最后更新人ID';
COMMENT ON COLUMN squad_chat.sq_mcp_server_version.last_updater_name IS '最后更新人姓名';
COMMENT ON COLUMN squad_chat.sq_mcp_server_version.last_update_time IS '最后更新时间';

ALTER TABLE squad_chat.sq_mcp_server
    ADD CONSTRAINT fk_mcp_server_latest_version
        FOREIGN KEY (mcp_server_id, latest_version_id)
            REFERENCES squad_chat.sq_mcp_server_version (mcp_server_id, mcp_server_version_id);

CREATE TABLE squad_chat.sq_tool
(
    id                BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    tenant_id         BIGINT         NOT NULL DEFAULT 100001,
    tool_id           BIGINT         NOT NULL UNIQUE CHECK (tool_id > 0),
    tool_code         VARCHAR(80)    NOT NULL UNIQUE CHECK (tool_code ~ '^[a-zA-Z0-9_-]+$'),
    tool_name         VARCHAR(120)   NOT NULL,
    display_alias     VARCHAR(60)    NOT NULL DEFAULT '',
    tool_type         VARCHAR(16)    NOT NULL CHECK (tool_type IN ('BUILTIN', 'HTTP', 'MCP')),
    status            VARCHAR(16)    NOT NULL DEFAULT 'ENABLED' CHECK (status IN ('ENABLED', 'DISABLED')),
    latest_version_id BIGINT,
    latest_version_no INTEGER        NOT NULL DEFAULT 0 CHECK (latest_version_no >= 0),
    latest_readiness  VARCHAR(16)    NOT NULL DEFAULT 'INCOMPLETE' CHECK (latest_readiness IN ('READY', 'INCOMPLETE')),
    revision          BIGINT         NOT NULL DEFAULT 0 CHECK (revision >= 0),
    deleted_at        TIMESTAMPTZ(3),
    creator_id        BIGINT         NOT NULL DEFAULT 0,
    creator_name      VARCHAR(50)    NOT NULL DEFAULT '',
    create_time       TIMESTAMPTZ(3) NOT NULL DEFAULT CURRENT_TIMESTAMP,
    last_updater_id   BIGINT         NOT NULL DEFAULT 0,
    last_updater_name VARCHAR(50)    NOT NULL DEFAULT '',
    last_update_time  TIMESTAMPTZ(3) NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT uk_tool_type UNIQUE (tool_id, tool_type)
);

COMMENT ON TABLE squad_chat.sq_tool IS '工具目录';
COMMENT ON COLUMN squad_chat.sq_tool.id IS '内部存储主键';
COMMENT ON COLUMN squad_chat.sq_tool.tool_id IS '工具业务ID';
COMMENT ON COLUMN squad_chat.sq_tool.tool_code IS '系统自动生成的工具编码';
COMMENT ON COLUMN squad_chat.sq_tool.tool_name IS '后台展示名称';
COMMENT ON COLUMN squad_chat.sq_tool.display_alias IS '聊天前端事件展示别称，留空回退工具名称';
COMMENT ON COLUMN squad_chat.sq_tool.tool_type IS '工具类型：内置实现、HTTP 接口或远程 MCP';
COMMENT ON COLUMN squad_chat.sq_tool.status IS '启停状态';
COMMENT ON COLUMN squad_chat.sq_tool.latest_version_id IS '最新配置版本ID';
COMMENT ON COLUMN squad_chat.sq_tool.latest_version_no IS '最新配置版本号';
COMMENT ON COLUMN squad_chat.sq_tool.latest_readiness IS '最新配置版本就绪状态';
COMMENT ON COLUMN squad_chat.sq_tool.revision IS '目录并发修订号';
COMMENT ON COLUMN squad_chat.sq_tool.deleted_at IS '逻辑删除时间，未删除为空';
COMMENT ON COLUMN squad_chat.sq_tool.creator_id IS '创建人ID';
COMMENT ON COLUMN squad_chat.sq_tool.creator_name IS '创建人姓名';
COMMENT ON COLUMN squad_chat.sq_tool.create_time IS '创建时间';
COMMENT ON COLUMN squad_chat.sq_tool.last_updater_id IS '最后更新人ID';
COMMENT ON COLUMN squad_chat.sq_tool.last_updater_name IS '最后更新人姓名';
COMMENT ON COLUMN squad_chat.sq_tool.last_update_time IS '最后更新时间';

CREATE TABLE squad_chat.sq_tool_version
(
    id                 BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    tool_version_id    BIGINT         NOT NULL UNIQUE CHECK (tool_version_id > 0),
    tool_id            BIGINT         NOT NULL,
    tool_type          VARCHAR(16)    NOT NULL,
    version_no         INTEGER        NOT NULL CHECK (version_no > 0),
    readiness          VARCHAR(16)    NOT NULL DEFAULT 'INCOMPLETE' CHECK (readiness IN ('READY', 'INCOMPLETE')),
    exposed_name       VARCHAR(64)    NOT NULL DEFAULT '' CHECK (exposed_name = '' OR exposed_name ~ '^[a-zA-Z0-9_-]+$'),
    description        TEXT           NOT NULL DEFAULT '',
    input_schema       JSONB          NOT NULL DEFAULT '{
      "type": "object",
      "properties": {}
    }'::jsonb
        CHECK (jsonb_typeof(input_schema) = 'object'),
    read_only          BOOLEAN        NOT NULL DEFAULT TRUE,
    implementation_key VARCHAR(160),
    mcp_server_id      BIGINT REFERENCES squad_chat.sq_mcp_server (mcp_server_id),
    remote_tool_name   VARCHAR(255),
    http_spec          JSONB CHECK (http_spec IS NULL OR jsonb_typeof(http_spec) = 'object'),
    creator_id         BIGINT         NOT NULL DEFAULT 0,
    creator_name       VARCHAR(50)    NOT NULL DEFAULT '',
    create_time        TIMESTAMPTZ(3) NOT NULL DEFAULT CURRENT_TIMESTAMP,
    last_updater_id    BIGINT         NOT NULL DEFAULT 0,
    last_updater_name  VARCHAR(50)    NOT NULL DEFAULT '',
    last_update_time   TIMESTAMPTZ(3) NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT uk_tool_version_number UNIQUE (tool_id, version_no),
    CONSTRAINT uk_tool_version_owner UNIQUE (tool_id, tool_version_id),
    CONSTRAINT fk_tool_version_type FOREIGN KEY (tool_id, tool_type) REFERENCES squad_chat.sq_tool (tool_id, tool_type),
    CONSTRAINT ck_tool_version_implementation CHECK (
        (tool_type = 'BUILTIN' AND mcp_server_id IS NULL AND remote_tool_name IS NULL AND http_spec IS NULL)
            OR
        (tool_type = 'HTTP' AND implementation_key IS NULL AND mcp_server_id IS NULL AND remote_tool_name IS NULL)
            OR (tool_type = 'MCP' AND implementation_key IS NULL AND http_spec IS NULL)
        )
);

COMMENT ON TABLE squad_chat.sq_tool_version IS '工具配置版本历史';
COMMENT ON COLUMN squad_chat.sq_tool_version.id IS '内部存储主键';
COMMENT ON COLUMN squad_chat.sq_tool_version.tool_version_id IS '工具配置版本业务ID';
COMMENT ON COLUMN squad_chat.sq_tool_version.tool_id IS '所属工具业务ID';
COMMENT ON COLUMN squad_chat.sq_tool_version.tool_type IS '工具实现来源，与所属工具一致';
COMMENT ON COLUMN squad_chat.sq_tool_version.version_no IS '配置版本号';
COMMENT ON COLUMN squad_chat.sq_tool_version.readiness IS '该版本就绪状态 READY就绪 INCOMPLETE未就绪';
COMMENT ON COLUMN squad_chat.sq_tool_version.exposed_name IS '暴露给模型的工具名称';
COMMENT ON COLUMN squad_chat.sq_tool_version.description IS '模型可见的工具用途说明';
COMMENT ON COLUMN squad_chat.sq_tool_version.input_schema IS '模型调用参数的 JSON Schema';
COMMENT ON COLUMN squad_chat.sq_tool_version.read_only IS '是否只读取信息、不产生外部副作用';
COMMENT ON COLUMN squad_chat.sq_tool_version.implementation_key IS '内置工具的实现标识';
COMMENT ON COLUMN squad_chat.sq_tool_version.mcp_server_id IS '远程工具关联的 MCP 服务业务ID';
COMMENT ON COLUMN squad_chat.sq_tool_version.remote_tool_name IS 'MCP 服务返回的工具名';
COMMENT ON COLUMN squad_chat.sq_tool_version.http_spec IS 'HTTP 工具的请求模板、凭据引用、超时与结果提取配置';
COMMENT ON COLUMN squad_chat.sq_tool_version.creator_id IS '创建人ID';
COMMENT ON COLUMN squad_chat.sq_tool_version.creator_name IS '创建人姓名';
COMMENT ON COLUMN squad_chat.sq_tool_version.create_time IS '创建时间';
COMMENT ON COLUMN squad_chat.sq_tool_version.last_updater_id IS '最后更新人ID';
COMMENT ON COLUMN squad_chat.sq_tool_version.last_updater_name IS '最后更新人姓名';
COMMENT ON COLUMN squad_chat.sq_tool_version.last_update_time IS '最后更新时间';

ALTER TABLE squad_chat.sq_tool
    ADD CONSTRAINT fk_tool_latest_version
        FOREIGN KEY (tool_id, latest_version_id)
            REFERENCES squad_chat.sq_tool_version (tool_id, tool_version_id);

CREATE TABLE squad_chat.sq_model_config
(
    id                BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    tenant_id         BIGINT         NOT NULL DEFAULT 100001,
    model_id          BIGINT         NOT NULL UNIQUE CHECK (model_id > 0),
    model_code        VARCHAR(40)    NOT NULL UNIQUE,
    model_name        VARCHAR(120)   NOT NULL,
    description       VARCHAR(500)   NOT NULL DEFAULT '',
    provider          VARCHAR(32)    NOT NULL CHECK (provider IN (
                                                                  'LM_STUDIO', 'OPENAI_COMPATIBLE', 'DEEPSEEK',
                                                                  'DASHSCOPE', 'OLLAMA', 'ZHIPU', 'MOONSHOT'
        )),
    base_url          VARCHAR(2048)  NOT NULL DEFAULT '',
    model_identifier  VARCHAR(160)   NOT NULL DEFAULT '',
    api_key           VARCHAR(512)   NOT NULL DEFAULT '',
    temperature       NUMERIC(4, 2) CHECK (temperature IS NULL OR (temperature >= 0 AND temperature <= 2)),
    max_tokens        INTEGER CHECK (max_tokens IS NULL OR (max_tokens >= 1 AND max_tokens <= 262144)),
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
COMMENT ON COLUMN squad_chat.sq_model_config.creator_id IS '创建人ID';
COMMENT ON COLUMN squad_chat.sq_model_config.creator_name IS '创建人姓名';
COMMENT ON COLUMN squad_chat.sq_model_config.create_time IS '创建时间';
COMMENT ON COLUMN squad_chat.sq_model_config.last_updater_id IS '最后更新人ID';
COMMENT ON COLUMN squad_chat.sq_model_config.last_updater_name IS '最后更新人姓名';
COMMENT ON COLUMN squad_chat.sq_model_config.last_update_time IS '最后更新时间';
COMMENT ON COLUMN squad_chat.sq_model_config.deleted_at IS '逻辑删除时间，为空表示未删除';

CREATE UNIQUE INDEX uk_model_config_default
    ON squad_chat.sq_model_config (tenant_id)
    WHERE is_default = TRUE AND deleted_at IS NULL;

CREATE INDEX idx_model_config_list
    ON squad_chat.sq_model_config (tenant_id, deleted_at, is_default DESC, last_update_time DESC);

CREATE TABLE squad_chat.sq_agent
(
    id                   BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    tenant_id            BIGINT         NOT NULL DEFAULT 100001,
    agent_id             BIGINT         NOT NULL UNIQUE CHECK (agent_id > 0),
    is_active_for_tenant BOOLEAN        NOT NULL DEFAULT FALSE,
    agent_code           VARCHAR(80)    NOT NULL UNIQUE CHECK (agent_code ~ '^[a-zA-Z0-9_-]+$'),
    agent_name           VARCHAR(120)   NOT NULL,
    display_alias        VARCHAR(60)    NOT NULL DEFAULT '',
    agent_type           VARCHAR(16)    NOT NULL CHECK (agent_type IN ('MASTER', 'SUB_AGENT')),
    status               VARCHAR(16)    NOT NULL DEFAULT 'ENABLED' CHECK (status IN ('ENABLED', 'DISABLED')),
    latest_version_id    BIGINT,
    latest_version_no    INTEGER        NOT NULL DEFAULT 0 CHECK (latest_version_no >= 0),
    latest_readiness     VARCHAR(16)    NOT NULL DEFAULT 'INCOMPLETE' CHECK (latest_readiness IN ('READY', 'INCOMPLETE')),
    current_release_id   BIGINT,
    revision             BIGINT         NOT NULL DEFAULT 0 CHECK (revision >= 0),
    deleted_at           TIMESTAMPTZ(3),
    creator_id           BIGINT         NOT NULL DEFAULT 0,
    creator_name         VARCHAR(50)    NOT NULL DEFAULT '',
    create_time          TIMESTAMPTZ(3) NOT NULL DEFAULT CURRENT_TIMESTAMP,
    last_updater_id      BIGINT         NOT NULL DEFAULT 0,
    last_updater_name    VARCHAR(50)    NOT NULL DEFAULT '',
    last_update_time     TIMESTAMPTZ(3) NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT ck_agent_release_master_only CHECK (agent_type = 'MASTER' OR current_release_id IS NULL)
);

COMMENT ON TABLE squad_chat.sq_agent IS 'Agent 目录';
COMMENT ON COLUMN squad_chat.sq_agent.id IS '内部存储主键';
COMMENT ON COLUMN squad_chat.sq_agent.agent_id IS '稳定 Agent 业务ID';
COMMENT ON COLUMN squad_chat.sq_agent.agent_code IS '系统自动生成的 Agent 编码';
COMMENT ON COLUMN squad_chat.sq_agent.agent_name IS '后台展示名称';
COMMENT ON COLUMN squad_chat.sq_agent.display_alias IS '聊天前端事件展示别称，留空回退 Agent 名称';
COMMENT ON COLUMN squad_chat.sq_agent.agent_type IS '主 Agent 或子 Agent 类型';
COMMENT ON COLUMN squad_chat.sq_agent.status IS '启停状态';
COMMENT ON COLUMN squad_chat.sq_agent.latest_version_id IS '最新配置版本ID';
COMMENT ON COLUMN squad_chat.sq_agent.latest_version_no IS '最新配置版本号';
COMMENT ON COLUMN squad_chat.sq_agent.latest_readiness IS '最新配置版本就绪状态';
COMMENT ON COLUMN squad_chat.sq_agent.current_release_id IS '当前生效的 Master 发布定格快照ID，子 Agent 恒为空';
COMMENT ON COLUMN squad_chat.sq_agent.revision IS '并发编辑版本';
COMMENT ON COLUMN squad_chat.sq_agent.deleted_at IS '逻辑删除时间，未删除为空';
COMMENT ON COLUMN squad_chat.sq_agent.creator_id IS '创建人ID';
COMMENT ON COLUMN squad_chat.sq_agent.creator_name IS '创建人姓名';
COMMENT ON COLUMN squad_chat.sq_agent.create_time IS '创建时间';
COMMENT ON COLUMN squad_chat.sq_agent.last_updater_id IS '最后更新人ID';
COMMENT ON COLUMN squad_chat.sq_agent.last_updater_name IS '最后更新人姓名';
COMMENT ON COLUMN squad_chat.sq_agent.last_update_time IS '最后更新时间';

CREATE TABLE squad_chat.sq_agent_version
(
    id                BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    agent_version_id  BIGINT         NOT NULL UNIQUE CHECK (agent_version_id > 0),
    agent_id          BIGINT         NOT NULL REFERENCES squad_chat.sq_agent (agent_id),
    version_no        INTEGER        NOT NULL CHECK (version_no > 0),
    readiness         VARCHAR(16)    NOT NULL DEFAULT 'INCOMPLETE' CHECK (readiness IN ('READY', 'INCOMPLETE')),
    description       VARCHAR(500)   NOT NULL DEFAULT '',
    prompt_sections   JSONB          NOT NULL DEFAULT '{}'::jsonb CHECK (jsonb_typeof(prompt_sections) = 'object'),
    system_prompt     TEXT           NOT NULL DEFAULT '',
    max_iters         INTEGER CHECK (max_iters IS NULL OR max_iters > 0),
    model_id          BIGINT REFERENCES squad_chat.sq_model_config (model_id),
    creator_id        BIGINT         NOT NULL DEFAULT 0,
    creator_name      VARCHAR(50)    NOT NULL DEFAULT '',
    create_time       TIMESTAMPTZ(3) NOT NULL DEFAULT CURRENT_TIMESTAMP,
    last_updater_id   BIGINT         NOT NULL DEFAULT 0,
    last_updater_name VARCHAR(50)    NOT NULL DEFAULT '',
    last_update_time  TIMESTAMPTZ(3) NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT uk_agent_version_number UNIQUE (agent_id, version_no),
    CONSTRAINT uk_agent_version_owner UNIQUE (agent_id, agent_version_id)
);

COMMENT ON TABLE squad_chat.sq_agent_version IS 'Agent 配置版本历史';
COMMENT ON COLUMN squad_chat.sq_agent_version.id IS '内部存储主键';
COMMENT ON COLUMN squad_chat.sq_agent_version.agent_version_id IS 'Agent 配置版本业务ID';
COMMENT ON COLUMN squad_chat.sq_agent_version.agent_id IS '所属 Agent 业务ID';
COMMENT ON COLUMN squad_chat.sq_agent_version.version_no IS '配置版本号';
COMMENT ON COLUMN squad_chat.sq_agent_version.readiness IS '该版本就绪状态 READY就绪 INCOMPLETE未就绪';
COMMENT ON COLUMN squad_chat.sq_agent_version.description IS 'Agent 职责描述';
COMMENT ON COLUMN squad_chat.sq_agent_version.prompt_sections IS '结构化提示词分块 JSON（role/goal/workflow/constraints/outputFormat）';
COMMENT ON COLUMN squad_chat.sq_agent_version.system_prompt IS '按结构化提示词拼装后的完整系统提示词';
COMMENT ON COLUMN squad_chat.sq_agent_version.max_iters IS '最大执行步数，空值使用平台默认值';
COMMENT ON COLUMN squad_chat.sq_agent_version.model_id IS '指定模型业务ID，为空时沿用平台默认模型';
COMMENT ON COLUMN squad_chat.sq_agent_version.creator_id IS '创建人ID';
COMMENT ON COLUMN squad_chat.sq_agent_version.creator_name IS '创建人姓名';
COMMENT ON COLUMN squad_chat.sq_agent_version.create_time IS '创建时间';
COMMENT ON COLUMN squad_chat.sq_agent_version.last_updater_id IS '最后更新人ID';
COMMENT ON COLUMN squad_chat.sq_agent_version.last_updater_name IS '最后更新人姓名';
COMMENT ON COLUMN squad_chat.sq_agent_version.last_update_time IS '最后更新时间';

ALTER TABLE squad_chat.sq_agent
    ADD CONSTRAINT fk_agent_latest_version
        FOREIGN KEY (agent_id, latest_version_id)
            REFERENCES squad_chat.sq_agent_version (agent_id, agent_version_id);

CREATE TABLE squad_chat.sq_agent_version_tool
(
    id                BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    agent_version_id  BIGINT         NOT NULL REFERENCES squad_chat.sq_agent_version (agent_version_id),
    tool_id           BIGINT         NOT NULL REFERENCES squad_chat.sq_tool (tool_id),
    sort_no           INTEGER        NOT NULL DEFAULT 0,
    creator_id        BIGINT         NOT NULL DEFAULT 0,
    creator_name      VARCHAR(50)    NOT NULL DEFAULT '',
    create_time       TIMESTAMPTZ(3) NOT NULL DEFAULT CURRENT_TIMESTAMP,
    last_updater_id   BIGINT         NOT NULL DEFAULT 0,
    last_updater_name VARCHAR(50)    NOT NULL DEFAULT '',
    last_update_time  TIMESTAMPTZ(3) NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT uk_agent_version_tool UNIQUE (agent_version_id, tool_id)
);

COMMENT ON TABLE squad_chat.sq_agent_version_tool IS 'Agent 配置版本的工具关联';
COMMENT ON COLUMN squad_chat.sq_agent_version_tool.id IS '内部存储主键';
COMMENT ON COLUMN squad_chat.sq_agent_version_tool.agent_version_id IS '所属 Agent 配置版本ID';
COMMENT ON COLUMN squad_chat.sq_agent_version_tool.tool_id IS '关联的工具业务ID';
COMMENT ON COLUMN squad_chat.sq_agent_version_tool.sort_no IS '展示顺序';
COMMENT ON COLUMN squad_chat.sq_agent_version_tool.creator_id IS '创建人ID';
COMMENT ON COLUMN squad_chat.sq_agent_version_tool.creator_name IS '创建人姓名';
COMMENT ON COLUMN squad_chat.sq_agent_version_tool.create_time IS '创建时间';
COMMENT ON COLUMN squad_chat.sq_agent_version_tool.last_updater_id IS '最后更新人ID';
COMMENT ON COLUMN squad_chat.sq_agent_version_tool.last_updater_name IS '最后更新人姓名';
COMMENT ON COLUMN squad_chat.sq_agent_version_tool.last_update_time IS '最后更新时间';

CREATE TABLE squad_chat.sq_agent_version_subagent
(
    id                     BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    master_version_id      BIGINT         NOT NULL REFERENCES squad_chat.sq_agent_version (agent_version_id),
    subagent_id            BIGINT         NOT NULL REFERENCES squad_chat.sq_agent (agent_id),
    delegation_name        VARCHAR(80)    NOT NULL CHECK (delegation_name ~ '^[a-zA-Z0-9_-]+$'),
    delegation_description VARCHAR(500),
    display_alias          VARCHAR(60)    NOT NULL DEFAULT '',
    sort_no                INTEGER        NOT NULL DEFAULT 0,
    creator_id             BIGINT         NOT NULL DEFAULT 0,
    creator_name           VARCHAR(50)    NOT NULL DEFAULT '',
    create_time            TIMESTAMPTZ(3) NOT NULL DEFAULT CURRENT_TIMESTAMP,
    last_updater_id        BIGINT         NOT NULL DEFAULT 0,
    last_updater_name      VARCHAR(50)    NOT NULL DEFAULT '',
    last_update_time       TIMESTAMPTZ(3) NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT uk_agent_version_subagent UNIQUE (master_version_id, subagent_id),
    CONSTRAINT uk_agent_version_delegation UNIQUE (master_version_id, delegation_name)
);

COMMENT ON TABLE squad_chat.sq_agent_version_subagent IS 'Master 配置版本的 Sub 委派关联';
COMMENT ON COLUMN squad_chat.sq_agent_version_subagent.id IS '内部存储主键';
COMMENT ON COLUMN squad_chat.sq_agent_version_subagent.master_version_id IS '所属 Master 配置版本ID';
COMMENT ON COLUMN squad_chat.sq_agent_version_subagent.subagent_id IS '关联的 Sub Agent 业务ID';
COMMENT ON COLUMN squad_chat.sq_agent_version_subagent.delegation_name IS '主 Agent 内唯一的委派名称';
COMMENT ON COLUMN squad_chat.sq_agent_version_subagent.delegation_description IS '在当前主 Agent 下的委派描述，留空使用子 Agent 职责描述';
COMMENT ON COLUMN squad_chat.sq_agent_version_subagent.display_alias IS '当前主 Agent 下的委派展示别称，留空回退子 Agent 别称或名称';
COMMENT ON COLUMN squad_chat.sq_agent_version_subagent.sort_no IS '展示顺序';
COMMENT ON COLUMN squad_chat.sq_agent_version_subagent.creator_id IS '创建人ID';
COMMENT ON COLUMN squad_chat.sq_agent_version_subagent.creator_name IS '创建人姓名';
COMMENT ON COLUMN squad_chat.sq_agent_version_subagent.create_time IS '创建时间';
COMMENT ON COLUMN squad_chat.sq_agent_version_subagent.last_updater_id IS '最后更新人ID';
COMMENT ON COLUMN squad_chat.sq_agent_version_subagent.last_updater_name IS '最后更新人姓名';
COMMENT ON COLUMN squad_chat.sq_agent_version_subagent.last_update_time IS '最后更新时间';

-- Master 发布定格快照：仅 Master 允许发布，发布时一次性冻结全链路版本图。
CREATE TABLE squad_chat.sq_agent_release
(
    id                   BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    release_id           BIGINT         NOT NULL UNIQUE CHECK (release_id > 0),
    master_agent_id      BIGINT         NOT NULL REFERENCES squad_chat.sq_agent (agent_id),
    release_no           INTEGER        NOT NULL CHECK (release_no > 0),
    master_version_id    BIGINT         NOT NULL REFERENCES squad_chat.sq_agent_version (agent_version_id),
    master_name          VARCHAR(120)   NOT NULL,
    master_display_alias VARCHAR(60)    NOT NULL DEFAULT '',
    model_id             BIGINT,
    model_snapshot       JSONB,
    dependency_digest    VARCHAR(64)    NOT NULL,
    publish_operation_id VARCHAR(64),
    published_at         TIMESTAMPTZ(3) NOT NULL DEFAULT CURRENT_TIMESTAMP,
    creator_id           BIGINT         NOT NULL DEFAULT 0,
    creator_name         VARCHAR(50)    NOT NULL DEFAULT '',
    create_time          TIMESTAMPTZ(3) NOT NULL DEFAULT CURRENT_TIMESTAMP,
    last_updater_id      BIGINT         NOT NULL DEFAULT 0,
    last_updater_name    VARCHAR(50)    NOT NULL DEFAULT '',
    last_update_time     TIMESTAMPTZ(3) NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT uk_agent_release_no UNIQUE (master_agent_id, release_no),
    CONSTRAINT uk_agent_release_owner UNIQUE (master_agent_id, release_id)
);

COMMENT ON TABLE squad_chat.sq_agent_release IS 'Master 发布定格快照';
COMMENT ON COLUMN squad_chat.sq_agent_release.id IS '内部存储主键';
COMMENT ON COLUMN squad_chat.sq_agent_release.release_id IS '发布快照业务ID';
COMMENT ON COLUMN squad_chat.sq_agent_release.master_agent_id IS '所属 Master Agent 业务ID';
COMMENT ON COLUMN squad_chat.sq_agent_release.release_no IS 'Master 发布序号';
COMMENT ON COLUMN squad_chat.sq_agent_release.master_version_id IS '定格的 Master 配置版本ID';
COMMENT ON COLUMN squad_chat.sq_agent_release.master_name IS '发布时定格的 Master 名称';
COMMENT ON COLUMN squad_chat.sq_agent_release.master_display_alias IS '发布时定格的 Master 展示别称';
COMMENT ON COLUMN squad_chat.sq_agent_release.model_id IS '发布定格时选用的模型业务ID';
COMMENT ON COLUMN squad_chat.sq_agent_release.model_snapshot IS '发布定格时的模型配置快照';
COMMENT ON COLUMN squad_chat.sq_agent_release.dependency_digest IS '发布定格的全链路版本摘要指纹';
COMMENT ON COLUMN squad_chat.sq_agent_release.publish_operation_id IS '发布操作幂等标识';
COMMENT ON COLUMN squad_chat.sq_agent_release.published_at IS '发布定格时间';
COMMENT ON COLUMN squad_chat.sq_agent_release.creator_id IS '创建人ID';
COMMENT ON COLUMN squad_chat.sq_agent_release.creator_name IS '创建人姓名';
COMMENT ON COLUMN squad_chat.sq_agent_release.create_time IS '创建时间';
COMMENT ON COLUMN squad_chat.sq_agent_release.last_updater_id IS '最后更新人ID';
COMMENT ON COLUMN squad_chat.sq_agent_release.last_updater_name IS '最后更新人姓名';
COMMENT ON COLUMN squad_chat.sq_agent_release.last_update_time IS '最后更新时间';

ALTER TABLE squad_chat.sq_agent
    ADD CONSTRAINT fk_agent_current_release
        FOREIGN KEY (agent_id, current_release_id)
            REFERENCES squad_chat.sq_agent_release (master_agent_id, release_id);

CREATE UNIQUE INDEX uk_agent_release_operation
    ON squad_chat.sq_agent_release (master_agent_id, publish_operation_id)
    WHERE publish_operation_id IS NOT NULL;

CREATE TABLE squad_chat.sq_agent_release_subagent
(
    id                     BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    release_id             BIGINT         NOT NULL REFERENCES squad_chat.sq_agent_release (release_id),
    subagent_id            BIGINT         NOT NULL REFERENCES squad_chat.sq_agent (agent_id),
    subagent_version_id    BIGINT         NOT NULL REFERENCES squad_chat.sq_agent_version (agent_version_id),
    subagent_name          VARCHAR(120)   NOT NULL,
    delegation_name        VARCHAR(80)    NOT NULL,
    delegation_description VARCHAR(500),
    display_alias          VARCHAR(60)    NOT NULL DEFAULT '',
    model_id               BIGINT,
    model_snapshot         JSONB,
    sort_no                INTEGER        NOT NULL DEFAULT 0,
    creator_id             BIGINT         NOT NULL DEFAULT 0,
    creator_name           VARCHAR(50)    NOT NULL DEFAULT '',
    create_time            TIMESTAMPTZ(3) NOT NULL DEFAULT CURRENT_TIMESTAMP,
    last_updater_id        BIGINT         NOT NULL DEFAULT 0,
    last_updater_name      VARCHAR(50)    NOT NULL DEFAULT '',
    last_update_time       TIMESTAMPTZ(3) NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT uk_agent_release_subagent UNIQUE (release_id, subagent_id),
    CONSTRAINT uk_agent_release_delegation UNIQUE (release_id, delegation_name)
);

COMMENT ON TABLE squad_chat.sq_agent_release_subagent IS 'Master 发布定格的 Sub 委派快照';
COMMENT ON COLUMN squad_chat.sq_agent_release_subagent.id IS '内部存储主键';
COMMENT ON COLUMN squad_chat.sq_agent_release_subagent.release_id IS '所属发布快照业务ID';
COMMENT ON COLUMN squad_chat.sq_agent_release_subagent.subagent_id IS '定格的 Sub Agent 业务ID';
COMMENT ON COLUMN squad_chat.sq_agent_release_subagent.subagent_version_id IS '定格的 Sub 配置版本ID';
COMMENT ON COLUMN squad_chat.sq_agent_release_subagent.subagent_name IS '发布时定格的 Sub 名称';
COMMENT ON COLUMN squad_chat.sq_agent_release_subagent.delegation_name IS '定格的委派名称';
COMMENT ON COLUMN squad_chat.sq_agent_release_subagent.delegation_description IS '定格的委派描述';
COMMENT ON COLUMN squad_chat.sq_agent_release_subagent.display_alias IS '定格的前端展示别称';
COMMENT ON COLUMN squad_chat.sq_agent_release_subagent.model_id IS '发布定格时子Agent选用的模型业务ID';
COMMENT ON COLUMN squad_chat.sq_agent_release_subagent.model_snapshot IS '发布定格时子Agent的模型配置快照';
COMMENT ON COLUMN squad_chat.sq_agent_release_subagent.sort_no IS '展示顺序';
COMMENT ON COLUMN squad_chat.sq_agent_release_subagent.creator_id IS '创建人ID';
COMMENT ON COLUMN squad_chat.sq_agent_release_subagent.creator_name IS '创建人姓名';
COMMENT ON COLUMN squad_chat.sq_agent_release_subagent.create_time IS '创建时间';
COMMENT ON COLUMN squad_chat.sq_agent_release_subagent.last_updater_id IS '最后更新人ID';
COMMENT ON COLUMN squad_chat.sq_agent_release_subagent.last_updater_name IS '最后更新人姓名';
COMMENT ON COLUMN squad_chat.sq_agent_release_subagent.last_update_time IS '最后更新时间';

CREATE TABLE squad_chat.sq_agent_release_tool
(
    id                     BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    release_id             BIGINT         NOT NULL REFERENCES squad_chat.sq_agent_release (release_id),
    owner_agent_id         BIGINT         NOT NULL REFERENCES squad_chat.sq_agent (agent_id),
    owner_agent_version_id BIGINT         NOT NULL REFERENCES squad_chat.sq_agent_version (agent_version_id),
    tool_id                BIGINT         NOT NULL REFERENCES squad_chat.sq_tool (tool_id),
    tool_version_id        BIGINT         NOT NULL REFERENCES squad_chat.sq_tool_version (tool_version_id),
    tool_name              VARCHAR(120)   NOT NULL,
    tool_display_alias     VARCHAR(60)    NOT NULL DEFAULT '',
    mcp_server_id          BIGINT REFERENCES squad_chat.sq_mcp_server (mcp_server_id),
    mcp_server_version_id  BIGINT REFERENCES squad_chat.sq_mcp_server_version (mcp_server_version_id),
    mcp_server_name        VARCHAR(120),
    sort_no                INTEGER        NOT NULL DEFAULT 0,
    creator_id             BIGINT         NOT NULL DEFAULT 0,
    creator_name           VARCHAR(50)    NOT NULL DEFAULT '',
    create_time            TIMESTAMPTZ(3) NOT NULL DEFAULT CURRENT_TIMESTAMP,
    last_updater_id        BIGINT         NOT NULL DEFAULT 0,
    last_updater_name      VARCHAR(50)    NOT NULL DEFAULT '',
    last_update_time       TIMESTAMPTZ(3) NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT uk_agent_release_tool UNIQUE (release_id, owner_agent_id, tool_id)
);

COMMENT ON TABLE squad_chat.sq_agent_release_tool IS 'Master 发布定格的工具与 MCP 快照';
COMMENT ON COLUMN squad_chat.sq_agent_release_tool.id IS '内部存储主键';
COMMENT ON COLUMN squad_chat.sq_agent_release_tool.release_id IS '所属发布快照业务ID';
COMMENT ON COLUMN squad_chat.sq_agent_release_tool.owner_agent_id IS '工具归属的 Agent 业务ID（Master 或 Sub）';
COMMENT ON COLUMN squad_chat.sq_agent_release_tool.owner_agent_version_id IS '工具归属的 Agent 配置版本ID';
COMMENT ON COLUMN squad_chat.sq_agent_release_tool.tool_id IS '定格的工具业务ID';
COMMENT ON COLUMN squad_chat.sq_agent_release_tool.tool_version_id IS '定格的工具配置版本ID';
COMMENT ON COLUMN squad_chat.sq_agent_release_tool.tool_name IS '发布时定格的工具名称';
COMMENT ON COLUMN squad_chat.sq_agent_release_tool.tool_display_alias IS '发布时定格的工具前端展示别称';
COMMENT ON COLUMN squad_chat.sq_agent_release_tool.mcp_server_id IS '若为 MCP 工具，定格的 MCP 服务业务ID';
COMMENT ON COLUMN squad_chat.sq_agent_release_tool.mcp_server_version_id IS '若为 MCP 工具，定格的 MCP 配置版本ID';
COMMENT ON COLUMN squad_chat.sq_agent_release_tool.mcp_server_name IS '发布时定格的 MCP 服务名称';
COMMENT ON COLUMN squad_chat.sq_agent_release_tool.sort_no IS '展示顺序';
COMMENT ON COLUMN squad_chat.sq_agent_release_tool.creator_id IS '创建人ID';
COMMENT ON COLUMN squad_chat.sq_agent_release_tool.creator_name IS '创建人姓名';
COMMENT ON COLUMN squad_chat.sq_agent_release_tool.create_time IS '创建时间';
COMMENT ON COLUMN squad_chat.sq_agent_release_tool.last_updater_id IS '最后更新人ID';
COMMENT ON COLUMN squad_chat.sq_agent_release_tool.last_updater_name IS '最后更新人姓名';
COMMENT ON COLUMN squad_chat.sq_agent_release_tool.last_update_time IS '最后更新时间';

CREATE INDEX idx_tool_version_mcp_server
    ON squad_chat.sq_tool_version (mcp_server_id)
    WHERE mcp_server_id IS NOT NULL;

CREATE INDEX idx_agent_version_tool_reverse
    ON squad_chat.sq_agent_version_tool (tool_id);

CREATE INDEX idx_agent_version_subagent_reverse
    ON squad_chat.sq_agent_version_subagent (subagent_id);

CREATE INDEX idx_agent_release_subagent_reverse
    ON squad_chat.sq_agent_release_subagent (subagent_id);

CREATE INDEX idx_agent_release_tool_reverse
    ON squad_chat.sq_agent_release_tool (tool_id);

CREATE INDEX idx_agent_release_mcp_reverse
    ON squad_chat.sq_agent_release_tool (mcp_server_id)
    WHERE mcp_server_id IS NOT NULL;

CREATE UNIQUE INDEX uk_agent_tenant_active
    ON squad_chat.sq_agent (tenant_id)
    WHERE is_active_for_tenant = TRUE AND deleted_at IS NULL;

CREATE INDEX idx_chat_conv_tenant_user
    ON squad_chat.sq_chat_conv (tenant_id, user_id, deleted_at);

-- 分布式 Turn 执行租约：准入层权威账本，由部分唯一索引裁决并发，不使用行级锁
CREATE TABLE squad_chat.sq_turn_lease
(
    id                BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    tenant_id         BIGINT         NOT NULL DEFAULT 100001,
    session_id        VARCHAR(64)    NOT NULL,
    conv_id           VARCHAR(64)    NOT NULL,
    turn_id           VARCHAR(64)    NOT NULL,
    run_id            VARCHAR(200),
    fence_token       VARCHAR(128)   NOT NULL,
    instance_id       VARCHAR(128)   NOT NULL,
    status            VARCHAR(16)    NOT NULL DEFAULT 'ACTIVE',
    lease_until       TIMESTAMPTZ(3) NOT NULL,
    heartbeat_at      TIMESTAMPTZ(3),
    version           BIGINT         NOT NULL DEFAULT 0 CHECK (version >= 0),
    creator_id        BIGINT         NOT NULL DEFAULT 0,
    creator_name      VARCHAR(50)    NOT NULL DEFAULT '',
    create_time       TIMESTAMPTZ(3) NOT NULL DEFAULT CURRENT_TIMESTAMP,
    last_updater_id   BIGINT         NOT NULL DEFAULT 0,
    last_updater_name VARCHAR(50)    NOT NULL DEFAULT '',
    last_update_time  TIMESTAMPTZ(3) NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE UNIQUE INDEX uk_turn_lease_session_active
    ON squad_chat.sq_turn_lease (session_id)
    WHERE status = 'ACTIVE';

CREATE UNIQUE INDEX uk_turn_lease_fence
    ON squad_chat.sq_turn_lease (fence_token);

CREATE INDEX idx_turn_lease_expiry
    ON squad_chat.sq_turn_lease (status, lease_until);

CREATE INDEX idx_turn_lease_conv
    ON squad_chat.sq_turn_lease (conv_id, create_time DESC);

COMMENT ON TABLE squad_chat.sq_turn_lease IS '分布式Turn执行租约，准入层权威账本';
COMMENT ON COLUMN squad_chat.sq_turn_lease.id IS '内部存储主键';
COMMENT ON COLUMN squad_chat.sq_turn_lease.tenant_id IS '归属企业业务ID';
COMMENT ON COLUMN squad_chat.sq_turn_lease.session_id IS '原生会话ID';
COMMENT ON COLUMN squad_chat.sq_turn_lease.conv_id IS '业务对话ID';
COMMENT ON COLUMN squad_chat.sq_turn_lease.turn_id IS '目标轮次ID';
COMMENT ON COLUMN squad_chat.sq_turn_lease.run_id IS '目标执行标识，提交时尚未生成可为空';
COMMENT ON COLUMN squad_chat.sq_turn_lease.fence_token IS '唯一持有人围栏标识，防旧轮次收尾误删新租约';
COMMENT ON COLUMN squad_chat.sq_turn_lease.instance_id IS '持有实例标识';
COMMENT ON COLUMN squad_chat.sq_turn_lease.status IS '租约状态 ACTIVE租用中 RELEASED已释放 EXPIRED已过期 TAKEN_OVER已接管';
COMMENT ON COLUMN squad_chat.sq_turn_lease.lease_until IS '租约到期时刻，以数据库时钟为准';
COMMENT ON COLUMN squad_chat.sq_turn_lease.heartbeat_at IS '最近心跳时刻';
COMMENT ON COLUMN squad_chat.sq_turn_lease.version IS '乐观锁版本号';
COMMENT ON COLUMN squad_chat.sq_turn_lease.creator_id IS '创建人ID';
COMMENT ON COLUMN squad_chat.sq_turn_lease.creator_name IS '创建人姓名';
COMMENT ON COLUMN squad_chat.sq_turn_lease.create_time IS '创建时间';
COMMENT ON COLUMN squad_chat.sq_turn_lease.last_updater_id IS '最后更新人ID';
COMMENT ON COLUMN squad_chat.sq_turn_lease.last_updater_name IS '最后更新人姓名';
COMMENT ON COLUMN squad_chat.sq_turn_lease.last_update_time IS '最后更新时间';

-- ==================== 业务配套模块：知识库、技能、模型监控 ====================
-- 借鉴 LangChat aigc_knowledge / aigc_docs / aigc_segment / aigc_vector_store /
-- aigc_skill / aigc_model_call_log 的业务语义，按本项目规范重建：
-- 业务ID与存储主键分离、全表 tenant_id、公共审计字段、修订号、逻辑删除、中文注释、
-- 状态用 CHECK 约束、扩展配置用 JSONB、并发一致性用条件更新与唯一约束（禁用悲观查询锁）。

CREATE TABLE squad_chat.sq_vector_store
(
    id                BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    tenant_id         BIGINT         NOT NULL DEFAULT 100001,
    vector_store_id   BIGINT         NOT NULL UNIQUE CHECK (vector_store_id > 0),
    store_code        VARCHAR(80)    NOT NULL UNIQUE CHECK (store_code ~ '^[a-zA-Z0-9_-]+$'),
    store_name        VARCHAR(120)   NOT NULL,
    provider          VARCHAR(32)    NOT NULL CHECK (provider IN ('PGVECTOR', 'MILVUS', 'QDRANT', 'WEAVIATE', 'ELASTICSEARCH')),
    host              VARCHAR(255)   NOT NULL DEFAULT '',
    port              INTEGER        CHECK (port IS NULL OR (port > 0 AND port <= 65535)),
    username          VARCHAR(120)   NOT NULL DEFAULT '',
    password          VARCHAR(512)   NOT NULL DEFAULT '',
    database_name     VARCHAR(120)   NOT NULL DEFAULT '',
    table_name        VARCHAR(255)   NOT NULL DEFAULT '',
    dimension         INTEGER        CHECK (dimension IS NULL OR dimension > 0),
    config_json       JSONB          NOT NULL DEFAULT '{}'::jsonb CHECK (jsonb_typeof(config_json) = 'object'),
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
CREATE INDEX idx_vector_store_tenant
    ON squad_chat.sq_vector_store (tenant_id, status, last_update_time DESC);

COMMENT ON TABLE squad_chat.sq_vector_store IS '向量库连接配置目录';
COMMENT ON COLUMN squad_chat.sq_vector_store.id IS '内部存储主键';
COMMENT ON COLUMN squad_chat.sq_vector_store.tenant_id IS '归属企业业务ID';
COMMENT ON COLUMN squad_chat.sq_vector_store.vector_store_id IS '向量库业务ID';
COMMENT ON COLUMN squad_chat.sq_vector_store.store_code IS '向量库唯一编码';
COMMENT ON COLUMN squad_chat.sq_vector_store.store_name IS '后台展示名称';
COMMENT ON COLUMN squad_chat.sq_vector_store.provider IS '供应商 PGVECTOR/MILVUS/QDRANT/WEAVIATE/ELASTICSEARCH';
COMMENT ON COLUMN squad_chat.sq_vector_store.host IS '服务地址';
COMMENT ON COLUMN squad_chat.sq_vector_store.port IS '服务端口';
COMMENT ON COLUMN squad_chat.sq_vector_store.username IS '连接用户名，接口回显脱敏';
COMMENT ON COLUMN squad_chat.sq_vector_store.password IS '连接密码，接口不回显';
COMMENT ON COLUMN squad_chat.sq_vector_store.database_name IS '数据库名称';
COMMENT ON COLUMN squad_chat.sq_vector_store.table_name IS '表名或集合名';
COMMENT ON COLUMN squad_chat.sq_vector_store.dimension IS '向量维数';
COMMENT ON COLUMN squad_chat.sq_vector_store.config_json IS '供应商专属扩展配置 JSON';
COMMENT ON COLUMN squad_chat.sq_vector_store.status IS '启停状态 ENABLED启用 DISABLED停用';
COMMENT ON COLUMN squad_chat.sq_vector_store.readiness IS '就绪状态 READY就绪 INCOMPLETE待补全';
COMMENT ON COLUMN squad_chat.sq_vector_store.revision IS '编辑乐观锁修订号';
COMMENT ON COLUMN squad_chat.sq_vector_store.creator_id IS '创建人ID';
COMMENT ON COLUMN squad_chat.sq_vector_store.creator_name IS '创建人姓名';
COMMENT ON COLUMN squad_chat.sq_vector_store.create_time IS '创建时间';
COMMENT ON COLUMN squad_chat.sq_vector_store.last_updater_id IS '最后更新人ID';
COMMENT ON COLUMN squad_chat.sq_vector_store.last_updater_name IS '最后更新人姓名';
COMMENT ON COLUMN squad_chat.sq_vector_store.last_update_time IS '最后更新时间';
COMMENT ON COLUMN squad_chat.sq_vector_store.deleted_at IS '逻辑删除时间，未删除为空';

CREATE TABLE squad_chat.sq_knowledge
(
    id                 BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    tenant_id          BIGINT         NOT NULL DEFAULT 100001,
    knowledge_id       BIGINT         NOT NULL UNIQUE CHECK (knowledge_id > 0),
    knowledge_code     VARCHAR(80)    NOT NULL UNIQUE CHECK (knowledge_code ~ '^[a-zA-Z0-9_-]+$'),
    knowledge_name     VARCHAR(120)   NOT NULL,
    description        VARCHAR(500)   NOT NULL DEFAULT '',
    cover_url          VARCHAR(500)   NOT NULL DEFAULT '',
    tags               VARCHAR(500)   NOT NULL DEFAULT '',
    vector_store_id    BIGINT         REFERENCES squad_chat.sq_vector_store (vector_store_id),
    embedding_model_id BIGINT         REFERENCES squad_chat.sq_model_config (model_id),
    max_results        INTEGER        NOT NULL DEFAULT 5 CHECK (max_results BETWEEN 1 AND 50),
    min_score          NUMERIC(5, 4)  NOT NULL DEFAULT 0.0000 CHECK (min_score >= 0 AND min_score <= 1),
    status             VARCHAR(16)    NOT NULL DEFAULT 'ENABLED' CHECK (status IN ('ENABLED', 'DISABLED')),
    readiness          VARCHAR(16)    NOT NULL DEFAULT 'INCOMPLETE' CHECK (readiness IN ('READY', 'INCOMPLETE')),
    revision           BIGINT         NOT NULL DEFAULT 0 CHECK (revision >= 0),
    creator_id         BIGINT         NOT NULL DEFAULT 0,
    creator_name       VARCHAR(50)    NOT NULL DEFAULT '',
    create_time        TIMESTAMPTZ(3) NOT NULL DEFAULT CURRENT_TIMESTAMP,
    last_updater_id    BIGINT         NOT NULL DEFAULT 0,
    last_updater_name  VARCHAR(50)    NOT NULL DEFAULT '',
    last_update_time   TIMESTAMPTZ(3) NOT NULL DEFAULT CURRENT_TIMESTAMP,
    deleted_at         TIMESTAMPTZ(3)
);
CREATE INDEX idx_knowledge_tenant
    ON squad_chat.sq_knowledge (tenant_id, status, last_update_time DESC);

COMMENT ON TABLE squad_chat.sq_knowledge IS '知识库目录';
COMMENT ON COLUMN squad_chat.sq_knowledge.id IS '内部存储主键';
COMMENT ON COLUMN squad_chat.sq_knowledge.tenant_id IS '归属企业业务ID';
COMMENT ON COLUMN squad_chat.sq_knowledge.knowledge_id IS '知识库业务ID';
COMMENT ON COLUMN squad_chat.sq_knowledge.knowledge_code IS '知识库唯一编码，供 Agent 工具引用';
COMMENT ON COLUMN squad_chat.sq_knowledge.knowledge_name IS '知识库名称';
COMMENT ON COLUMN squad_chat.sq_knowledge.description IS '知识库描述';
COMMENT ON COLUMN squad_chat.sq_knowledge.cover_url IS '封面地址';
COMMENT ON COLUMN squad_chat.sq_knowledge.tags IS '标签，逗号分隔';
COMMENT ON COLUMN squad_chat.sq_knowledge.vector_store_id IS '绑定的向量库业务ID';
COMMENT ON COLUMN squad_chat.sq_knowledge.embedding_model_id IS '绑定的向量模型业务ID';
COMMENT ON COLUMN squad_chat.sq_knowledge.max_results IS '单次召回最大条数';
COMMENT ON COLUMN squad_chat.sq_knowledge.min_score IS '召回最低分数阈值';
COMMENT ON COLUMN squad_chat.sq_knowledge.status IS '启停状态 ENABLED启用 DISABLED停用';
COMMENT ON COLUMN squad_chat.sq_knowledge.readiness IS '就绪状态 READY就绪 INCOMPLETE待补全';
COMMENT ON COLUMN squad_chat.sq_knowledge.revision IS '编辑乐观锁修订号';
COMMENT ON COLUMN squad_chat.sq_knowledge.creator_id IS '创建人ID';
COMMENT ON COLUMN squad_chat.sq_knowledge.creator_name IS '创建人姓名';
COMMENT ON COLUMN squad_chat.sq_knowledge.create_time IS '创建时间';
COMMENT ON COLUMN squad_chat.sq_knowledge.last_updater_id IS '最后更新人ID';
COMMENT ON COLUMN squad_chat.sq_knowledge.last_updater_name IS '最后更新人姓名';
COMMENT ON COLUMN squad_chat.sq_knowledge.last_update_time IS '最后更新时间';
COMMENT ON COLUMN squad_chat.sq_knowledge.deleted_at IS '逻辑删除时间，未删除为空';

CREATE TABLE squad_chat.sq_knowledge_doc
(
    id                 BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    tenant_id          BIGINT         NOT NULL DEFAULT 100001,
    doc_id             BIGINT         NOT NULL UNIQUE CHECK (doc_id > 0),
    knowledge_id       BIGINT         NOT NULL REFERENCES squad_chat.sq_knowledge (knowledge_id),
    parent_id          BIGINT,
    name               VARCHAR(255)   NOT NULL,
    doc_type           VARCHAR(24)    NOT NULL DEFAULT 'FILE' CHECK (doc_type IN ('FILE', 'FOLDER', 'URL', 'TEXT')),
    extension          VARCHAR(32)    NOT NULL DEFAULT '',
    storage_key        VARCHAR(500)   NOT NULL DEFAULT '',
    source_url         VARCHAR(1000)  NOT NULL DEFAULT '',
    content            TEXT           NOT NULL DEFAULT '',
    size_bytes         BIGINT         NOT NULL DEFAULT 0 CHECK (size_bytes >= 0),
    enabled            BOOLEAN        NOT NULL DEFAULT TRUE,
    indexing_status    VARCHAR(24)    NOT NULL DEFAULT 'PENDING' CHECK (indexing_status IN ('PENDING', 'RUNNING', 'SUCCESS', 'FAILED')),
    embed_status       VARCHAR(24)    NOT NULL DEFAULT 'PENDING' CHECK (embed_status IN ('PENDING', 'RUNNING', 'SUCCESS', 'FAILED')),
    embed_error        VARCHAR(1000)  NOT NULL DEFAULT '',
    embed_start_time   TIMESTAMPTZ(3),
    embed_end_time     TIMESTAMPTZ(3),
    ingestion_config   JSONB          NOT NULL DEFAULT '{}'::jsonb CHECK (jsonb_typeof(ingestion_config) = 'object'),
    revision           BIGINT         NOT NULL DEFAULT 0 CHECK (revision >= 0),
    creator_id         BIGINT         NOT NULL DEFAULT 0,
    creator_name       VARCHAR(50)    NOT NULL DEFAULT '',
    create_time        TIMESTAMPTZ(3) NOT NULL DEFAULT CURRENT_TIMESTAMP,
    last_updater_id    BIGINT         NOT NULL DEFAULT 0,
    last_updater_name  VARCHAR(50)    NOT NULL DEFAULT '',
    last_update_time   TIMESTAMPTZ(3) NOT NULL DEFAULT CURRENT_TIMESTAMP,
    deleted_at         TIMESTAMPTZ(3)
);
CREATE INDEX idx_knowledge_doc_knowledge
    ON squad_chat.sq_knowledge_doc (knowledge_id, parent_id, create_time DESC);
CREATE INDEX idx_knowledge_doc_status
    ON squad_chat.sq_knowledge_doc (tenant_id, indexing_status);

COMMENT ON TABLE squad_chat.sq_knowledge_doc IS '知识库文档与目录节点';
COMMENT ON COLUMN squad_chat.sq_knowledge_doc.id IS '内部存储主键';
COMMENT ON COLUMN squad_chat.sq_knowledge_doc.tenant_id IS '归属企业业务ID';
COMMENT ON COLUMN squad_chat.sq_knowledge_doc.doc_id IS '文档业务ID';
COMMENT ON COLUMN squad_chat.sq_knowledge_doc.knowledge_id IS '所属知识库业务ID';
COMMENT ON COLUMN squad_chat.sq_knowledge_doc.parent_id IS '父目录节点业务ID，根节点为空';
COMMENT ON COLUMN squad_chat.sq_knowledge_doc.name IS '文档或目录名称';
COMMENT ON COLUMN squad_chat.sq_knowledge_doc.doc_type IS '节点类型 FILE文件 FOLDER目录 URL链接 TEXT文本';
COMMENT ON COLUMN squad_chat.sq_knowledge_doc.extension IS '文件扩展名，不含点';
COMMENT ON COLUMN squad_chat.sq_knowledge_doc.storage_key IS '原始文件存储对象键';
COMMENT ON COLUMN squad_chat.sq_knowledge_doc.source_url IS '链接型文档的来源地址';
COMMENT ON COLUMN squad_chat.sq_knowledge_doc.content IS '文本型文档正文或解析后内容';
COMMENT ON COLUMN squad_chat.sq_knowledge_doc.size_bytes IS '原始文件字节大小';
COMMENT ON COLUMN squad_chat.sq_knowledge_doc.enabled IS '是否参与检索';
COMMENT ON COLUMN squad_chat.sq_knowledge_doc.indexing_status IS '索引状态 PENDING待处理 RUNNING处理中 SUCCESS成功 FAILED失败';
COMMENT ON COLUMN squad_chat.sq_knowledge_doc.embed_status IS '向量化状态 PENDING待处理 RUNNING处理中 SUCCESS成功 FAILED失败';
COMMENT ON COLUMN squad_chat.sq_knowledge_doc.embed_error IS '向量化错误信息';
COMMENT ON COLUMN squad_chat.sq_knowledge_doc.embed_start_time IS '向量化开始时间';
COMMENT ON COLUMN squad_chat.sq_knowledge_doc.embed_end_time IS '向量化结束时间';
COMMENT ON COLUMN squad_chat.sq_knowledge_doc.ingestion_config IS '分段与解析配置 JSON';
COMMENT ON COLUMN squad_chat.sq_knowledge_doc.revision IS '编辑乐观锁修订号';
COMMENT ON COLUMN squad_chat.sq_knowledge_doc.creator_id IS '创建人ID';
COMMENT ON COLUMN squad_chat.sq_knowledge_doc.creator_name IS '创建人姓名';
COMMENT ON COLUMN squad_chat.sq_knowledge_doc.create_time IS '创建时间';
COMMENT ON COLUMN squad_chat.sq_knowledge_doc.last_updater_id IS '最后更新人ID';
COMMENT ON COLUMN squad_chat.sq_knowledge_doc.last_updater_name IS '最后更新人姓名';
COMMENT ON COLUMN squad_chat.sq_knowledge_doc.last_update_time IS '最后更新时间';
COMMENT ON COLUMN squad_chat.sq_knowledge_doc.deleted_at IS '逻辑删除时间，未删除为空';

CREATE TABLE squad_chat.sq_knowledge_segment
(
    id                BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    tenant_id         BIGINT         NOT NULL DEFAULT 100001,
    segment_id        BIGINT         NOT NULL UNIQUE CHECK (segment_id > 0),
    doc_id            BIGINT         NOT NULL REFERENCES squad_chat.sq_knowledge_doc (doc_id),
    knowledge_id      BIGINT         NOT NULL REFERENCES squad_chat.sq_knowledge (knowledge_id),
    index_hash        VARCHAR(80)    NOT NULL DEFAULT '',
    name              VARCHAR(255)   NOT NULL DEFAULT '',
    position_no       INTEGER        NOT NULL DEFAULT 0 CHECK (position_no >= 0),
    content           TEXT           NOT NULL DEFAULT '',
    status            VARCHAR(24)    NOT NULL DEFAULT 'PENDING' CHECK (status IN ('PENDING', 'RUNNING', 'SUCCESS', 'FAILED')),
    enabled           BOOLEAN        NOT NULL DEFAULT TRUE,
    revision          BIGINT         NOT NULL DEFAULT 0 CHECK (revision >= 0),
    creator_id        BIGINT         NOT NULL DEFAULT 0,
    creator_name      VARCHAR(50)    NOT NULL DEFAULT '',
    create_time       TIMESTAMPTZ(3) NOT NULL DEFAULT CURRENT_TIMESTAMP,
    last_updater_id   BIGINT         NOT NULL DEFAULT 0,
    last_updater_name VARCHAR(50)    NOT NULL DEFAULT '',
    last_update_time  TIMESTAMPTZ(3) NOT NULL DEFAULT CURRENT_TIMESTAMP,
    deleted_at        TIMESTAMPTZ(3)
);
CREATE INDEX idx_knowledge_segment_doc
    ON squad_chat.sq_knowledge_segment (doc_id, position_no);
CREATE INDEX idx_knowledge_segment_knowledge
    ON squad_chat.sq_knowledge_segment (knowledge_id, enabled, status);

COMMENT ON TABLE squad_chat.sq_knowledge_segment IS '知识库文档切片';
COMMENT ON COLUMN squad_chat.sq_knowledge_segment.id IS '内部存储主键';
COMMENT ON COLUMN squad_chat.sq_knowledge_segment.tenant_id IS '归属企业业务ID';
COMMENT ON COLUMN squad_chat.sq_knowledge_segment.segment_id IS '切片业务ID';
COMMENT ON COLUMN squad_chat.sq_knowledge_segment.doc_id IS '所属文档业务ID';
COMMENT ON COLUMN squad_chat.sq_knowledge_segment.knowledge_id IS '所属知识库业务ID';
COMMENT ON COLUMN squad_chat.sq_knowledge_segment.index_hash IS '切片内容摘要，用于增量索引比对';
COMMENT ON COLUMN squad_chat.sq_knowledge_segment.name IS '切片所属文档名称';
COMMENT ON COLUMN squad_chat.sq_knowledge_segment.position_no IS '文档内切片序号';
COMMENT ON COLUMN squad_chat.sq_knowledge_segment.content IS '切片正文';
COMMENT ON COLUMN squad_chat.sq_knowledge_segment.status IS '索引状态 PENDING待处理 RUNNING处理中 SUCCESS成功 FAILED失败';
COMMENT ON COLUMN squad_chat.sq_knowledge_segment.enabled IS '是否参与检索';
COMMENT ON COLUMN squad_chat.sq_knowledge_segment.revision IS '编辑乐观锁修订号';
COMMENT ON COLUMN squad_chat.sq_knowledge_segment.creator_id IS '创建人ID';
COMMENT ON COLUMN squad_chat.sq_knowledge_segment.creator_name IS '创建人姓名';
COMMENT ON COLUMN squad_chat.sq_knowledge_segment.create_time IS '创建时间';
COMMENT ON COLUMN squad_chat.sq_knowledge_segment.last_updater_id IS '最后更新人ID';
COMMENT ON COLUMN squad_chat.sq_knowledge_segment.last_updater_name IS '最后更新人姓名';
COMMENT ON COLUMN squad_chat.sq_knowledge_segment.last_update_time IS '最后更新时间';
COMMENT ON COLUMN squad_chat.sq_knowledge_segment.deleted_at IS '逻辑删除时间，未删除为空';

CREATE TABLE squad_chat.sq_knowledge_index_task
(
    id                BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    tenant_id         BIGINT         NOT NULL DEFAULT 100001,
    task_id           BIGINT         NOT NULL UNIQUE CHECK (task_id > 0),
    knowledge_id      BIGINT         NOT NULL REFERENCES squad_chat.sq_knowledge (knowledge_id),
    doc_id            BIGINT         NOT NULL REFERENCES squad_chat.sq_knowledge_doc (doc_id),
    status            VARCHAR(24)    NOT NULL DEFAULT 'PENDING' CHECK (status IN ('PENDING', 'RUNNING', 'SUCCESS', 'FAILED', 'CANCELLED')),
    stage             VARCHAR(32)    NOT NULL DEFAULT 'PARSE',
    retry_count       INTEGER        NOT NULL DEFAULT 0 CHECK (retry_count >= 0),
    error_message     VARCHAR(1000)  NOT NULL DEFAULT '',
    instance_id       VARCHAR(120)   NOT NULL DEFAULT '',
    started_at        TIMESTAMPTZ(3),
    finished_at       TIMESTAMPTZ(3),
    revision          BIGINT         NOT NULL DEFAULT 0 CHECK (revision >= 0),
    creator_id        BIGINT         NOT NULL DEFAULT 0,
    creator_name      VARCHAR(50)    NOT NULL DEFAULT '',
    create_time       TIMESTAMPTZ(3) NOT NULL DEFAULT CURRENT_TIMESTAMP,
    last_updater_id   BIGINT         NOT NULL DEFAULT 0,
    last_updater_name VARCHAR(50)    NOT NULL DEFAULT '',
    last_update_time  TIMESTAMPTZ(3) NOT NULL DEFAULT CURRENT_TIMESTAMP
);
CREATE INDEX idx_knowledge_task_status
    ON squad_chat.sq_knowledge_index_task (status, create_time);
CREATE INDEX idx_knowledge_task_doc
    ON squad_chat.sq_knowledge_index_task (doc_id, create_time DESC);

COMMENT ON TABLE squad_chat.sq_knowledge_index_task IS '知识库异步索引任务与看门狗账本';
COMMENT ON COLUMN squad_chat.sq_knowledge_index_task.id IS '内部存储主键';
COMMENT ON COLUMN squad_chat.sq_knowledge_index_task.tenant_id IS '归属企业业务ID';
COMMENT ON COLUMN squad_chat.sq_knowledge_index_task.task_id IS '任务业务ID';
COMMENT ON COLUMN squad_chat.sq_knowledge_index_task.knowledge_id IS '目标知识库业务ID';
COMMENT ON COLUMN squad_chat.sq_knowledge_index_task.doc_id IS '目标文档业务ID';
COMMENT ON COLUMN squad_chat.sq_knowledge_index_task.status IS '任务状态 PENDING待处理 RUNNING处理中 SUCCESS成功 FAILED失败 CANCELLED已取消';
COMMENT ON COLUMN squad_chat.sq_knowledge_index_task.stage IS '当前阶段 PARSE解析 CHUNK分段 EMBED向量化 PERSIST落库';
COMMENT ON COLUMN squad_chat.sq_knowledge_index_task.retry_count IS '已重试次数';
COMMENT ON COLUMN squad_chat.sq_knowledge_index_task.error_message IS '失败原因摘要';
COMMENT ON COLUMN squad_chat.sq_knowledge_index_task.instance_id IS '领取任务的应用实例标识';
COMMENT ON COLUMN squad_chat.sq_knowledge_index_task.started_at IS '开始处理时间';
COMMENT ON COLUMN squad_chat.sq_knowledge_index_task.finished_at IS '结束时间';
COMMENT ON COLUMN squad_chat.sq_knowledge_index_task.revision IS '状态迁移乐观锁修订号';
COMMENT ON COLUMN squad_chat.sq_knowledge_index_task.creator_id IS '创建人ID';
COMMENT ON COLUMN squad_chat.sq_knowledge_index_task.creator_name IS '创建人姓名';
COMMENT ON COLUMN squad_chat.sq_knowledge_index_task.create_time IS '创建时间';
COMMENT ON COLUMN squad_chat.sq_knowledge_index_task.last_updater_id IS '最后更新人ID';
COMMENT ON COLUMN squad_chat.sq_knowledge_index_task.last_updater_name IS '最后更新人姓名';
COMMENT ON COLUMN squad_chat.sq_knowledge_index_task.last_update_time IS '最后更新时间';

CREATE TABLE squad_chat.sq_skill
(
    id                  BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    tenant_id           BIGINT         NOT NULL DEFAULT 100001,
    skill_id            BIGINT         NOT NULL UNIQUE CHECK (skill_id > 0),
    skill_code          VARCHAR(80)    NOT NULL UNIQUE CHECK (skill_code ~ '^[a-zA-Z0-9_-]+$'),
    title               VARCHAR(255)   NOT NULL,
    description         VARCHAR(1000)  NOT NULL DEFAULT '',
    license             VARCHAR(100)   NOT NULL DEFAULT '',
    tags                VARCHAR(500)   NOT NULL DEFAULT '',
    entry_file          VARCHAR(255)   NOT NULL DEFAULT 'SKILL.md',
    package_size        BIGINT         NOT NULL DEFAULT 0 CHECK (package_size >= 0),
    file_count          INTEGER        NOT NULL DEFAULT 0 CHECK (file_count >= 0),
    storage_key         VARCHAR(500)   NOT NULL DEFAULT '',
    package_filename    VARCHAR(255)   NOT NULL DEFAULT '',
    local_path          VARCHAR(500)   NOT NULL DEFAULT '',
    latest_version_id   BIGINT,
    latest_version_no   INTEGER        NOT NULL DEFAULT 0 CHECK (latest_version_no >= 0),
    latest_readiness    VARCHAR(16)    NOT NULL DEFAULT 'INCOMPLETE' CHECK (latest_readiness IN ('READY', 'INCOMPLETE')),
    status              VARCHAR(16)    NOT NULL DEFAULT 'ENABLED' CHECK (status IN ('ENABLED', 'DISABLED')),
    revision            BIGINT         NOT NULL DEFAULT 0 CHECK (revision >= 0),
    creator_id          BIGINT         NOT NULL DEFAULT 0,
    creator_name        VARCHAR(50)    NOT NULL DEFAULT '',
    create_time         TIMESTAMPTZ(3) NOT NULL DEFAULT CURRENT_TIMESTAMP,
    last_updater_id     BIGINT         NOT NULL DEFAULT 0,
    last_updater_name   VARCHAR(50)    NOT NULL DEFAULT '',
    last_update_time    TIMESTAMPTZ(3) NOT NULL DEFAULT CURRENT_TIMESTAMP,
    deleted_at          TIMESTAMPTZ(3)
);
CREATE INDEX idx_skill_tenant
    ON squad_chat.sq_skill (tenant_id, status, last_update_time DESC);

COMMENT ON TABLE squad_chat.sq_skill IS '技能包目录';
COMMENT ON COLUMN squad_chat.sq_skill.id IS '内部存储主键';
COMMENT ON COLUMN squad_chat.sq_skill.tenant_id IS '归属企业业务ID';
COMMENT ON COLUMN squad_chat.sq_skill.skill_id IS '技能业务ID';
COMMENT ON COLUMN squad_chat.sq_skill.skill_code IS '技能唯一标识，取自 SKILL.md frontmatter 的 name，运行时作为工具名';
COMMENT ON COLUMN squad_chat.sq_skill.title IS '技能标题';
COMMENT ON COLUMN squad_chat.sq_skill.description IS '技能描述，来自 frontmatter';
COMMENT ON COLUMN squad_chat.sq_skill.license IS '开源协议';
COMMENT ON COLUMN squad_chat.sq_skill.tags IS '标签，逗号分隔';
COMMENT ON COLUMN squad_chat.sq_skill.entry_file IS '入口文档相对路径';
COMMENT ON COLUMN squad_chat.sq_skill.package_size IS '原始技能包字节大小';
COMMENT ON COLUMN squad_chat.sq_skill.file_count IS '包内文件数量';
COMMENT ON COLUMN squad_chat.sq_skill.storage_key IS '原始技能包存储对象键';
COMMENT ON COLUMN squad_chat.sq_skill.package_filename IS '原始技能包文件名';
COMMENT ON COLUMN squad_chat.sq_skill.local_path IS '技能工作区相对路径';
COMMENT ON COLUMN squad_chat.sq_skill.latest_version_id IS '最新配置版本业务ID';
COMMENT ON COLUMN squad_chat.sq_skill.latest_version_no IS '最新配置版本号';
COMMENT ON COLUMN squad_chat.sq_skill.latest_readiness IS '最新版本就绪状态 READY就绪 INCOMPLETE待补全';
COMMENT ON COLUMN squad_chat.sq_skill.status IS '启停状态 ENABLED启用 DISABLED停用';
COMMENT ON COLUMN squad_chat.sq_skill.revision IS '目录并发修订号';
COMMENT ON COLUMN squad_chat.sq_skill.creator_id IS '创建人ID';
COMMENT ON COLUMN squad_chat.sq_skill.creator_name IS '创建人姓名';
COMMENT ON COLUMN squad_chat.sq_skill.create_time IS '创建时间';
COMMENT ON COLUMN squad_chat.sq_skill.last_updater_id IS '最后更新人ID';
COMMENT ON COLUMN squad_chat.sq_skill.last_updater_name IS '最后更新人姓名';
COMMENT ON COLUMN squad_chat.sq_skill.last_update_time IS '最后更新时间';
COMMENT ON COLUMN squad_chat.sq_skill.deleted_at IS '逻辑删除时间，未删除为空';

CREATE TABLE squad_chat.sq_skill_version
(
    id                BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    tenant_id         BIGINT         NOT NULL DEFAULT 100001,
    skill_version_id  BIGINT         NOT NULL UNIQUE CHECK (skill_version_id > 0),
    skill_id          BIGINT         NOT NULL REFERENCES squad_chat.sq_skill (skill_id),
    version_no        INTEGER        NOT NULL CHECK (version_no > 0),
    title             VARCHAR(255)   NOT NULL,
    description       VARCHAR(1000)  NOT NULL DEFAULT '',
    entry_file        VARCHAR(255)   NOT NULL DEFAULT 'SKILL.md',
    frontmatter_json  JSONB          NOT NULL DEFAULT '{}'::jsonb CHECK (jsonb_typeof(frontmatter_json) = 'object'),
    storage_key       VARCHAR(500)   NOT NULL DEFAULT '',
    local_path        VARCHAR(500)   NOT NULL DEFAULT '',
    package_size      BIGINT         NOT NULL DEFAULT 0 CHECK (package_size >= 0),
    file_count        INTEGER        NOT NULL DEFAULT 0 CHECK (file_count >= 0),
    readiness         VARCHAR(16)    NOT NULL DEFAULT 'INCOMPLETE' CHECK (readiness IN ('READY', 'INCOMPLETE')),
    revision          BIGINT         NOT NULL DEFAULT 0 CHECK (revision >= 0),
    creator_id        BIGINT         NOT NULL DEFAULT 0,
    creator_name      VARCHAR(50)    NOT NULL DEFAULT '',
    create_time       TIMESTAMPTZ(3) NOT NULL DEFAULT CURRENT_TIMESTAMP,
    last_updater_id   BIGINT         NOT NULL DEFAULT 0,
    last_updater_name VARCHAR(50)    NOT NULL DEFAULT '',
    last_update_time  TIMESTAMPTZ(3) NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT uk_skill_version_number UNIQUE (skill_id, version_no),
    CONSTRAINT uk_skill_version_owner UNIQUE (skill_id, skill_version_id)
);
CREATE INDEX idx_skill_version_skill
    ON squad_chat.sq_skill_version (skill_id, version_no DESC);

COMMENT ON TABLE squad_chat.sq_skill_version IS '技能包配置版本历史';
COMMENT ON COLUMN squad_chat.sq_skill_version.id IS '内部存储主键';
COMMENT ON COLUMN squad_chat.sq_skill_version.tenant_id IS '归属企业业务ID';
COMMENT ON COLUMN squad_chat.sq_skill_version.skill_version_id IS '技能版本业务ID';
COMMENT ON COLUMN squad_chat.sq_skill_version.skill_id IS '所属技能业务ID';
COMMENT ON COLUMN squad_chat.sq_skill_version.version_no IS '单调递增版本号';
COMMENT ON COLUMN squad_chat.sq_skill_version.title IS '该版本技能标题';
COMMENT ON COLUMN squad_chat.sq_skill_version.description IS '该版本技能描述';
COMMENT ON COLUMN squad_chat.sq_skill_version.entry_file IS '该版本入口文档相对路径';
COMMENT ON COLUMN squad_chat.sq_skill_version.frontmatter_json IS '该版本 SKILL.md frontmatter 定格内容';
COMMENT ON COLUMN squad_chat.sq_skill_version.storage_key IS '该版本原始技能包存储对象键';
COMMENT ON COLUMN squad_chat.sq_skill_version.local_path IS '该版本技能工作区相对路径';
COMMENT ON COLUMN squad_chat.sq_skill_version.package_size IS '该版本包字节大小';
COMMENT ON COLUMN squad_chat.sq_skill_version.file_count IS '该版本包内文件数量';
COMMENT ON COLUMN squad_chat.sq_skill_version.readiness IS '就绪状态 READY就绪 INCOMPLETE待补全';
COMMENT ON COLUMN squad_chat.sq_skill_version.revision IS '编辑乐观锁修订号';
COMMENT ON COLUMN squad_chat.sq_skill_version.creator_id IS '创建人ID';
COMMENT ON COLUMN squad_chat.sq_skill_version.creator_name IS '创建人姓名';
COMMENT ON COLUMN squad_chat.sq_skill_version.create_time IS '创建时间';
COMMENT ON COLUMN squad_chat.sq_skill_version.last_updater_id IS '最后更新人ID';
COMMENT ON COLUMN squad_chat.sq_skill_version.last_updater_name IS '最后更新人姓名';
COMMENT ON COLUMN squad_chat.sq_skill_version.last_update_time IS '最后更新时间';

CREATE TABLE squad_chat.sq_agent_version_skill
(
    id                BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    tenant_id         BIGINT         NOT NULL DEFAULT 100001,
    agent_version_id  BIGINT         NOT NULL REFERENCES squad_chat.sq_agent_version (agent_version_id),
    skill_version_id  BIGINT         NOT NULL REFERENCES squad_chat.sq_skill_version (skill_version_id),
    exposed_name      VARCHAR(80)    NOT NULL,
    creator_id        BIGINT         NOT NULL DEFAULT 0,
    creator_name      VARCHAR(50)    NOT NULL DEFAULT '',
    create_time       TIMESTAMPTZ(3) NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT uk_agent_version_skill UNIQUE (agent_version_id, skill_version_id)
);
CREATE INDEX idx_agent_version_skill_version
    ON squad_chat.sq_agent_version_skill (skill_version_id);

COMMENT ON TABLE squad_chat.sq_agent_version_skill IS 'Agent 配置版本的技能关联';
COMMENT ON COLUMN squad_chat.sq_agent_version_skill.id IS '内部存储主键';
COMMENT ON COLUMN squad_chat.sq_agent_version_skill.tenant_id IS '归属企业业务ID';
COMMENT ON COLUMN squad_chat.sq_agent_version_skill.agent_version_id IS 'Agent 配置版本业务ID';
COMMENT ON COLUMN squad_chat.sq_agent_version_skill.skill_version_id IS '定格的技能版本业务ID';
COMMENT ON COLUMN squad_chat.sq_agent_version_skill.exposed_name IS '运行时暴露给模型的工具名';
COMMENT ON COLUMN squad_chat.sq_agent_version_skill.creator_id IS '创建人ID';
COMMENT ON COLUMN squad_chat.sq_agent_version_skill.creator_name IS '创建人姓名';
COMMENT ON COLUMN squad_chat.sq_agent_version_skill.create_time IS '创建时间';

CREATE TABLE squad_chat.sq_model_call_log
(
    id                BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    tenant_id         BIGINT         NOT NULL DEFAULT 100001,
    log_id            BIGINT         NOT NULL UNIQUE CHECK (log_id > 0),
    model_id          BIGINT,
    model_code        VARCHAR(80)    NOT NULL DEFAULT '',
    model_name        VARCHAR(160)   NOT NULL DEFAULT '',
    provider          VARCHAR(32)    NOT NULL DEFAULT '',
    call_type         VARCHAR(24)    NOT NULL DEFAULT 'CHAT' CHECK (call_type IN ('CHAT', 'EMBEDDING', 'IMAGE', 'OCR')),
    scene             VARCHAR(48)    NOT NULL DEFAULT 'AGENT_CHAT',
    status            VARCHAR(16)    NOT NULL DEFAULT 'SUCCESS' CHECK (status IN ('SUCCESS', 'ERROR')),
    input_token       INTEGER        NOT NULL DEFAULT 0 CHECK (input_token >= 0),
    output_token      INTEGER        NOT NULL DEFAULT 0 CHECK (output_token >= 0),
    total_token       INTEGER        NOT NULL DEFAULT 0 CHECK (total_token >= 0),
    duration_ms       BIGINT         NOT NULL DEFAULT 0 CHECK (duration_ms >= 0),
    item_count        INTEGER        NOT NULL DEFAULT 0 CHECK (item_count >= 0),
    error_message     VARCHAR(500)   NOT NULL DEFAULT '',
    session_id        VARCHAR(160)   NOT NULL DEFAULT '',
    interaction_id    VARCHAR(160)   NOT NULL DEFAULT '',
    creator_id        BIGINT         NOT NULL DEFAULT 0,
    creator_name      VARCHAR(50)    NOT NULL DEFAULT '',
    create_time       TIMESTAMPTZ(3) NOT NULL DEFAULT CURRENT_TIMESTAMP
);
CREATE INDEX idx_model_call_log_window
    ON squad_chat.sq_model_call_log (tenant_id, create_time DESC);
CREATE INDEX idx_model_call_log_model
    ON squad_chat.sq_model_call_log (model_id, create_time DESC);

COMMENT ON TABLE squad_chat.sq_model_call_log IS '模型调用监控明细，只追加不修改';
COMMENT ON COLUMN squad_chat.sq_model_call_log.id IS '内部存储主键';
COMMENT ON COLUMN squad_chat.sq_model_call_log.tenant_id IS '归属企业业务ID';
COMMENT ON COLUMN squad_chat.sq_model_call_log.log_id IS '日志业务ID';
COMMENT ON COLUMN squad_chat.sq_model_call_log.model_id IS '模型配置业务ID，可为空表示兜底模型';
COMMENT ON COLUMN squad_chat.sq_model_call_log.model_code IS '模型编码';
COMMENT ON COLUMN squad_chat.sq_model_call_log.model_name IS '上游真实模型标识';
COMMENT ON COLUMN squad_chat.sq_model_call_log.provider IS '模型供应商';
COMMENT ON COLUMN squad_chat.sq_model_call_log.call_type IS '调用类型 CHAT对话 EMBEDDING向量 IMAGE文生图 OCR图像识别';
COMMENT ON COLUMN squad_chat.sq_model_call_log.scene IS '调用场景 AGENT_CHAT/KNOWLEDGE_INDEX/KNOWLEDGE_RETRIEVE 等';
COMMENT ON COLUMN squad_chat.sq_model_call_log.status IS '调用结果 SUCCESS成功 ERROR失败';
COMMENT ON COLUMN squad_chat.sq_model_call_log.input_token IS '输入 Token 数';
COMMENT ON COLUMN squad_chat.sq_model_call_log.output_token IS '输出 Token 数';
COMMENT ON COLUMN squad_chat.sq_model_call_log.total_token IS '总 Token 数';
COMMENT ON COLUMN squad_chat.sq_model_call_log.duration_ms IS '调用耗时毫秒';
COMMENT ON COLUMN squad_chat.sq_model_call_log.item_count IS '批量调用处理条目数';
COMMENT ON COLUMN squad_chat.sq_model_call_log.error_message IS '错误信息摘要，不含密钥与上下文正文';
COMMENT ON COLUMN squad_chat.sq_model_call_log.session_id IS '原生会话ID';
COMMENT ON COLUMN squad_chat.sq_model_call_log.interaction_id IS '交互ID';
COMMENT ON COLUMN squad_chat.sq_model_call_log.creator_id IS '触发用户ID';
COMMENT ON COLUMN squad_chat.sq_model_call_log.creator_name IS '触发用户姓名';
COMMENT ON COLUMN squad_chat.sq_model_call_log.create_time IS '调用发生时间';
