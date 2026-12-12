-- 本期增量迁移：分布式 Turn 执行租约与跨实例中断
-- 基线同步位置：server/v2-server/src/main/resources/db/migration/V1__baseline.sql、deploy/db/v2-init.sql

-- 分布式 Turn 执行租约：准入层权威账本，由部分唯一索引裁决并发，不使用行级锁
CREATE TABLE squad_chat.sq_turn_lease
(
    id                 BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    tenant_id          BIGINT         NOT NULL DEFAULT 100001,
    session_id         VARCHAR(64)    NOT NULL,
    conv_id            VARCHAR(64)    NOT NULL,
    turn_id            VARCHAR(64)    NOT NULL,
    run_id             VARCHAR(200),
    fence_token        VARCHAR(128)   NOT NULL,
    instance_id        VARCHAR(128)   NOT NULL,
    status             VARCHAR(16)    NOT NULL DEFAULT 'ACTIVE',
    lease_until        TIMESTAMPTZ(3) NOT NULL,
    heartbeat_at       TIMESTAMPTZ(3),
    version            BIGINT         NOT NULL DEFAULT 0 CHECK (version >= 0),
    creator_id         BIGINT         NOT NULL DEFAULT 0,
    creator_name       VARCHAR(50)    NOT NULL DEFAULT '',
    create_time        TIMESTAMPTZ(3) NOT NULL DEFAULT CURRENT_TIMESTAMP,
    last_updater_id    BIGINT         NOT NULL DEFAULT 0,
    last_updater_name  VARCHAR(50)    NOT NULL DEFAULT '',
    last_update_time   TIMESTAMPTZ(3) NOT NULL DEFAULT CURRENT_TIMESTAMP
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
