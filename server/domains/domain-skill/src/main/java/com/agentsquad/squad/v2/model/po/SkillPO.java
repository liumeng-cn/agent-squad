package com.agentsquad.squad.v2.model.po;

import com.agentsquad.squad.v2.enums.ConfigReadiness;
import com.agentsquad.squad.v2.enums.ConfigStatus;
import com.baomidou.mybatisplus.annotation.FieldStrategy;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.Instant;

/**
 * 技能包目录
 * <p>
 * 映射 sq_skill，维护 SKILL.md 标识、包与工作区位置、最新版本指针和启停状态。
 */
@Data
@TableName(value = "sq_skill", schema = "squad")
public class SkillPO {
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
     * 技能业务ID
     */
    private Long skillId;

    /**
     * 技能唯一标识，取自 SKILL.md frontmatter 的 name
     */
    private String skillCode;

    /**
     * 技能标题
     */
    private String title;

    /**
     * 技能描述
     */
    private String description;

    /**
     * 开源协议
     */
    private String license;

    /**
     * 标签，逗号分隔
     */
    private String tags;

    /**
     * 入口文档相对路径
     */
    private String entryFile;

    /**
     * 原始技能包字节大小
     */
    private Long packageSize;

    /**
     * 包内文件数量
     */
    private Integer fileCount;

    /**
     * 原始技能包存储对象键
     */
    private String storageKey;

    /**
     * 原始技能包文件名
     */
    private String packageFilename;

    /**
     * 技能工作区相对路径
     */
    private String localPath;

    /**
     * 最新配置版本业务ID
     */
    private Long latestVersionId;

    /**
     * 最新配置版本号
     */
    private Integer latestVersionNo;

    /**
     * 最新版本就绪状态
     */
    private ConfigReadiness latestReadiness;

    /**
     * 启停状态
     */
    private ConfigStatus status;

    /**
     * 目录并发修订号
     */
    private Long revision;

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

    /**
     * 最后更新人ID
     */
    private Long lastUpdaterId;

    /**
     * 最后更新人姓名
     */
    private String lastUpdaterName;

    /**
     * 最后更新时间，由数据库维护
     */
    @TableField(insertStrategy = FieldStrategy.NEVER)
    private Instant lastUpdateTime;

    /**
     * 逻辑删除时间，未删除为空
     */
    private Instant deletedAt;
}
