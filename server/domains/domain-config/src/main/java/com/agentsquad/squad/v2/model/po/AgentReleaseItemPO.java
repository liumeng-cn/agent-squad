package com.agentsquad.squad.v2.model.po;

import com.agentsquad.squad.v2.config.JsonbTypeHandler;
import com.agentsquad.squad.v2.enums.AgentBindingTargetType;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.util.Map;

/**
 * Master 发布定格统一明细快照实体
 * <p>
 * 映射 sq_cfg_agent_release_item，通过 targetType 统一承载工具/MCP、子 Agent 委派、技能与知识库的发布定格快照。
 */
@Data
@TableName(value = "sq_cfg_agent_release_item", schema = "squad", autoResultMap = true)
public class AgentReleaseItemPO {
    /**
     * 内部主键
     */
    @TableId(type = IdType.AUTO)
    private Long id;

    /**
     * 所属发布快照业务ID
     */
    private Long releaseId;

    /**
     * 明细归属的 Agent 业务ID（Master 或 Sub）
     */
    private Long ownerAgentId;

    /**
     * 明细归属的 Agent 配置版本ID
     */
    private Long ownerAgentVersionId;

    /**
     * 定格目标类型
     */
    private AgentBindingTargetType targetType;

    /**
     * 定格的目标资源业务ID
     */
    private Long targetId;

    /**
     * 定格的目标配置版本ID
     */
    private Long targetVersionId;

    /**
     * 发布时定格的目标名称
     */
    private String targetName;

    /**
     * 发布时定格的前端展示别称
     */
    private String displayAlias;

    /**
     * 定格的绑定名，如子 Agent 委派名或技能暴露工具名
     */
    private String bindingName;

    /**
     * 二级依赖业务ID（MCP 工具存 mcpServerId，子 Agent 存 modelId）
     */
    private Long secondaryTargetId;

    /**
     * 二级依赖配置版本ID（如 mcpServerVersionId）
     */
    private Long secondaryTargetVersionId;

    /**
     * 发布时定格的二级依赖名称（如 MCP 服务名称）
     */
    private String secondaryTargetName;

    /**
     * 类型差异化定格快照 JSON（如子 Agent 委派描述与模型配置快照）
     */
    @TableField(typeHandler = JsonbTypeHandler.class)
    private Map<String, Object> snapshotJson;

    /**
     * 展示顺序
     */
    private Integer sortNo;

    /**
     * 创建人ID
     */
    private Long creatorId;

    /**
     * 更新人ID
     */
    private Long lastUpdaterId;
}
