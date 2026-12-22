package com.agentsquad.squad.v2.model.po;

import com.baomidou.mybatisplus.annotation.FieldStrategy;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.Instant;

/**
 * Agent 配置版本的技能关联
 * <p>
 * 映射 sq_cfg_agent_version_skill，把技能按版本定格到 Agent 配置版本，纳入发布依赖检查。
 */
@Data
@TableName(value = "sq_cfg_agent_version_skill", schema = "squad")
public class AgentVersionSkillPO {
    /**
     * 内部存储主键
     */
    @TableId(type = IdType.AUTO)
    private Long id;

    /**
     * 归属企业业务ID
     */
    private Long tenantId = 100001L;

    /**
     * Agent 配置版本业务ID
     */
    private Long agentVersionId;

    /**
     * 定格的技能版本业务ID
     */
    private Long skillVersionId;

    /**
     * 运行时暴露给模型的工具名
     */
    private String exposedName;

    /**
     * 创建人ID
     */
    private Long creatorId;

    /**
     * 创建人姓名
     */
    private String creatorName;

    /**
     * 创建时间，由数据库填充
     */
    @TableField(insertStrategy = FieldStrategy.NEVER)
    private Instant createTime;
}
