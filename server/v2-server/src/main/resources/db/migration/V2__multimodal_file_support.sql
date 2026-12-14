-- 多模态文件支持：企业配置、模型多模态能力与聊天文件登记。

CREATE TABLE squad_chat.sq_tenant_config
(
    id                  BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    tenant_id           BIGINT         NOT NULL DEFAULT 100001,
    enterprise_type     VARCHAR(64)    NOT NULL DEFAULT 'ASSISTANT',
    file_upload_enabled BOOLEAN        NOT NULL DEFAULT FALSE,
    file_policy_json    JSONB          NOT NULL DEFAULT '{}'::jsonb CHECK (jsonb_typeof(file_policy_json) = 'object'),
    ui_feature_json     JSONB          NOT NULL DEFAULT '{}'::jsonb CHECK (jsonb_typeof(ui_feature_json) = 'object'),
    file_retention_days INTEGER        NOT NULL DEFAULT 90 CHECK (file_retention_days >= 0 AND file_retention_days <= 3650),
    revision            BIGINT         NOT NULL DEFAULT 0 CHECK (revision >= 0),
    creator_id          BIGINT         NOT NULL DEFAULT 0,
    creator_name        VARCHAR(50)    NOT NULL DEFAULT '',
    create_time         TIMESTAMPTZ(3) NOT NULL DEFAULT CURRENT_TIMESTAMP,
    last_updater_id     BIGINT         NOT NULL DEFAULT 0,
    last_updater_name   VARCHAR(50)    NOT NULL DEFAULT '',
    last_update_time    TIMESTAMPTZ(3) NOT NULL DEFAULT CURRENT_TIMESTAMP,
    deleted_at          TIMESTAMPTZ(3)
);

CREATE UNIQUE INDEX uk_tenant_config_tenant_active
    ON squad_chat.sq_tenant_config (tenant_id)
    WHERE deleted_at IS NULL;

COMMENT ON TABLE squad_chat.sq_tenant_config IS '企业级文件上传与界面能力配置';
COMMENT ON COLUMN squad_chat.sq_tenant_config.id IS '内部存储主键';
COMMENT ON COLUMN squad_chat.sq_tenant_config.tenant_id IS '归属企业业务ID';
COMMENT ON COLUMN squad_chat.sq_tenant_config.enterprise_type IS '企业类型，当前固定为 ASSISTANT 助手型企业';
COMMENT ON COLUMN squad_chat.sq_tenant_config.file_upload_enabled IS '是否开启文件上传能力';
COMMENT ON COLUMN squad_chat.sq_tenant_config.file_policy_json IS '文件上传策略 JSON，含全局限制与分类型策略';
COMMENT ON COLUMN squad_chat.sq_tenant_config.ui_feature_json IS '前端界面能力开关 JSON';
COMMENT ON COLUMN squad_chat.sq_tenant_config.file_retention_days IS '文件保留天数，0 表示不自动清理';
COMMENT ON COLUMN squad_chat.sq_tenant_config.revision IS '编辑乐观锁修订号';
COMMENT ON COLUMN squad_chat.sq_tenant_config.creator_id IS '创建人ID';
COMMENT ON COLUMN squad_chat.sq_tenant_config.creator_name IS '创建人姓名';
COMMENT ON COLUMN squad_chat.sq_tenant_config.create_time IS '创建时间';
COMMENT ON COLUMN squad_chat.sq_tenant_config.last_updater_id IS '最后更新人ID';
COMMENT ON COLUMN squad_chat.sq_tenant_config.last_updater_name IS '最后更新人姓名';
COMMENT ON COLUMN squad_chat.sq_tenant_config.last_update_time IS '最后更新时间';
COMMENT ON COLUMN squad_chat.sq_tenant_config.deleted_at IS '逻辑删除时间，未删除为空';

ALTER TABLE squad_chat.sq_model_config
    ADD COLUMN supports_image_input   BOOLEAN NOT NULL DEFAULT FALSE,
    ADD COLUMN capabilities_json      JSONB   NOT NULL DEFAULT '{}'::jsonb CHECK (jsonb_typeof(capabilities_json) = 'object'),
    ADD COLUMN multimodal_params_json JSONB   NOT NULL DEFAULT '{}'::jsonb CHECK (jsonb_typeof(multimodal_params_json) = 'object');

COMMENT ON COLUMN squad_chat.sq_model_config.supports_image_input IS '是否显式声明支持图片输入';
COMMENT ON COLUMN squad_chat.sq_model_config.capabilities_json IS '模型能力声明 JSON，如支持图片输入等';
COMMENT ON COLUMN squad_chat.sq_model_config.multimodal_params_json IS '多模态调用参数 JSON，如图片数量、尺寸与压缩质量';

CREATE TABLE squad_chat.sq_chat_file
(
    id                BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    tenant_id         BIGINT         NOT NULL DEFAULT 100001,
    file_id           VARCHAR(64)    NOT NULL UNIQUE,
    user_id           BIGINT         NOT NULL,
    conv_id           VARCHAR(64),
    session_id        VARCHAR(64),
    interaction_id    VARCHAR(64),
    category          VARCHAR(32)    NOT NULL CHECK (category IN ('IMAGE', 'DOCUMENT', 'AUDIO', 'VIDEO')),
    original_name     VARCHAR(255)   NOT NULL,
    extension         VARCHAR(32)    NOT NULL,
    mime_type         VARCHAR(128)   NOT NULL,
    size_bytes        BIGINT         NOT NULL CHECK (size_bytes >= 0),
    sha256            VARCHAR(64)    NOT NULL DEFAULT '',
    meta_json         JSONB          NOT NULL DEFAULT '{}'::jsonb CHECK (jsonb_typeof(meta_json) = 'object'),
    storage_type      VARCHAR(32)    NOT NULL DEFAULT 'LOCAL' CHECK (storage_type IN ('LOCAL', 'OSS', 'MINIO')),
    storage_key       VARCHAR(512)   NOT NULL,
    status            VARCHAR(16)    NOT NULL DEFAULT 'TEMP' CHECK (status IN ('TEMP', 'BOUND', 'DELETED')),
    expires_at        TIMESTAMPTZ(3),
    revision          BIGINT         NOT NULL DEFAULT 0 CHECK (revision >= 0),
    creator_id        BIGINT         NOT NULL DEFAULT 0,
    creator_name      VARCHAR(50)    NOT NULL DEFAULT '',
    create_time       TIMESTAMPTZ(3) NOT NULL DEFAULT CURRENT_TIMESTAMP,
    last_updater_id   BIGINT         NOT NULL DEFAULT 0,
    last_updater_name VARCHAR(50)    NOT NULL DEFAULT '',
    last_update_time  TIMESTAMPTZ(3) NOT NULL DEFAULT CURRENT_TIMESTAMP,
    deleted_at        TIMESTAMPTZ(3)
);

CREATE INDEX idx_chat_file_tenant_status_expires
    ON squad_chat.sq_chat_file (tenant_id, status, expires_at);

CREATE INDEX idx_chat_file_conv_id
    ON squad_chat.sq_chat_file (conv_id);

CREATE INDEX idx_chat_file_user_status
    ON squad_chat.sq_chat_file (user_id, status);

COMMENT ON TABLE squad_chat.sq_chat_file IS '聊天文件登记';
COMMENT ON COLUMN squad_chat.sq_chat_file.id IS '内部存储主键';
COMMENT ON COLUMN squad_chat.sq_chat_file.tenant_id IS '归属企业业务ID';
COMMENT ON COLUMN squad_chat.sq_chat_file.file_id IS '文件业务ID';
COMMENT ON COLUMN squad_chat.sq_chat_file.user_id IS '上传用户ID';
COMMENT ON COLUMN squad_chat.sq_chat_file.conv_id IS '绑定对话ID，TEMP 状态可为空';
COMMENT ON COLUMN squad_chat.sq_chat_file.session_id IS '上传时的原生会话ID';
COMMENT ON COLUMN squad_chat.sq_chat_file.interaction_id IS '上传时的交互ID';
COMMENT ON COLUMN squad_chat.sq_chat_file.category IS '文件类型 IMAGE图片 DOCUMENT文档 AUDIO音频 VIDEO视频';
COMMENT ON COLUMN squad_chat.sq_chat_file.original_name IS '原始文件名';
COMMENT ON COLUMN squad_chat.sq_chat_file.extension IS '文件扩展名，不含点';
COMMENT ON COLUMN squad_chat.sq_chat_file.mime_type IS 'MIME 类型';
COMMENT ON COLUMN squad_chat.sq_chat_file.size_bytes IS '文件字节大小';
COMMENT ON COLUMN squad_chat.sq_chat_file.sha256 IS '文件内容 SHA256 摘要';
COMMENT ON COLUMN squad_chat.sq_chat_file.meta_json IS '附加元数据 JSON，如宽高、时长等';
COMMENT ON COLUMN squad_chat.sq_chat_file.storage_type IS '存储类型 LOCAL本地 OSS对象存储 MINIO自建对象存储';
COMMENT ON COLUMN squad_chat.sq_chat_file.storage_key IS '存储对象键，本地存储为相对路径';
COMMENT ON COLUMN squad_chat.sq_chat_file.status IS '登记状态 TEMP临时 BOUND已绑定对话 DELETED已删除';
COMMENT ON COLUMN squad_chat.sq_chat_file.expires_at IS '临时文件过期时间，绑定后为空';
COMMENT ON COLUMN squad_chat.sq_chat_file.revision IS '登记乐观锁修订号';
COMMENT ON COLUMN squad_chat.sq_chat_file.creator_id IS '创建人ID';
COMMENT ON COLUMN squad_chat.sq_chat_file.creator_name IS '创建人姓名';
COMMENT ON COLUMN squad_chat.sq_chat_file.create_time IS '创建时间';
COMMENT ON COLUMN squad_chat.sq_chat_file.last_updater_id IS '最后更新人ID';
COMMENT ON COLUMN squad_chat.sq_chat_file.last_updater_name IS '最后更新人姓名';
COMMENT ON COLUMN squad_chat.sq_chat_file.last_update_time IS '最后更新时间';
COMMENT ON COLUMN squad_chat.sq_chat_file.deleted_at IS '逻辑删除时间，未删除为空';
