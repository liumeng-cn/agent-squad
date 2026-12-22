package com.agentsquad.squad.v2.model.po;

import com.agentsquad.squad.v2.model.bo.KeyValueBO;
import com.agentsquad.squad.v2.config.JsonbTypeHandler;
import com.agentsquad.squad.v2.enums.ConfigReadiness;
import com.agentsquad.squad.v2.enums.McpTransport;
import com.baomidou.mybatisplus.annotation.*;
import lombok.Data;

import java.time.Instant;
import java.util.List;

/**
 * MCP 配置版本历史
 * <p>
 * 映射 sq_cfg_mcp_server_version，每次保存新增一条不可变配置版本；凭据只保存引用名。
 */
@Data
@TableName(value = "sq_cfg_mcp_server_version", schema = "squad", autoResultMap = true)
public class McpServerVersionPO {
    /**
     * 存储主键
     */
    @TableId(type = IdType.AUTO)
    private Long id;

    /**
     * 版本业务ID
     */
    private Long mcpServerVersionId;

    /**
     * 服务业务ID
     */
    private Long mcpServerId;

    /**
     * 配置版本号
     */
    private Integer versionNo;

    /**
     * 版本就绪状态
     */
    private ConfigReadiness readiness;

    /**
     * 传输方式
     */
    private McpTransport transportType;

    /**
     * 远程连接地址
     */
    private String endpoint;

    /**
     * 凭据引用名
     */
    private String credentialRef;

    /**
     * 附加请求头
     */
    @TableField(typeHandler = JsonbTypeHandler.class)
    private List<KeyValueBO> requestHeaders;

    /**
     * 连接与调用超时毫秒数
     */
    private Integer timeoutMs;

    /**
     * 创建人ID
     */
    private Long creatorId;

    /**
     * 最后更新人ID
     */
    private Long lastUpdaterId;

    /**
     * 创建时间
     */
    @TableField(insertStrategy = FieldStrategy.NEVER)
    private Instant createTime;

    /**
     * 最后更新时间
     */
    @TableField(insertStrategy = FieldStrategy.NEVER)
    private Instant lastUpdateTime;
}
