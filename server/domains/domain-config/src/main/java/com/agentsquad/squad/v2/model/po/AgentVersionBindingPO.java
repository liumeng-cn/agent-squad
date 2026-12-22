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
 * Agent 配置版本统一关联表实体
 * <p>
 * 映射 sq_cfg_agent_version_binding，通过 targetType 区分工具、子 Agent 委派、技能与知识库绑定。
 */
@Data
@TableName(value = "sq_cfg_agent_version_binding", schema = "squad", autoResultMap = true)
public class AgentVersionBindingPO {
    /**
     * 内部主键
     */
    @TableId(type = IdType.AUTO)
    private Long id;

    /**
     * 归属企业业务ID
     */
    private Long tenantId;

    /**
     * 所属 Agent 配置版本ID
     */
    private Long agentVersionId;

    /**
     * 关联目标类型
     */
    private AgentBindingTargetType targetType;

    /**
     * 关联目标资源业务ID
     */
    private Long targetId;

    /**
     * 可选锁定的目标版本业务ID，留空表示动态跟随最新配置版本
     */
    private Long targetVersionId;

    /**
     * 版本同类型内唯一绑定名，如子 Agent 委派名或技能暴露工具名
     */
    private String bindingName;

    /**
     * 类型差异化扩展属性 JSON，如委派描述、展示别称或检索覆盖参数
     */
    @TableField(typeHandler = JsonbTypeHandler.class)
    private Map<String, Object> bindingMeta;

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
