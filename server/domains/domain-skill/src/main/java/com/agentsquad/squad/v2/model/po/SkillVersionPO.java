package com.agentsquad.squad.v2.model.po;

import com.agentsquad.squad.v2.config.JsonbTypeHandler;
import com.agentsquad.squad.v2.enums.ConfigReadiness;
import com.baomidou.mybatisplus.annotation.FieldStrategy;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.Instant;
import java.util.Map;

/**
 * 技能包配置版本
 * <p>
 * 映射 sq_skill_version，定格某一版本技能包的 frontmatter、存储位置与就绪状态，供发布依赖检查引用。
 */
@Data
@TableName(value = "sq_skill_version", schema = "squad", autoResultMap = true)
public class SkillVersionPO {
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
     * 技能版本业务ID
     */
    private Long skillVersionId;

    /**
     * 所属技能业务ID
     */
    private Long skillId;

    /**
     * 单调递增版本号
     */
    private Integer versionNo;

    /**
     * 该版本技能标题
     */
    private String title;

    /**
     * 该版本技能描述
     */
    private String description;

    /**
     * 该版本入口文档相对路径
     */
    private String entryFile;

    /**
     * 该版本 SKILL.md frontmatter 定格内容
     */
    @TableField(typeHandler = JsonbTypeHandler.class)
    private Map<String, Object> frontmatterJson;

    /**
     * 该版本原始技能包存储对象键
     */
    private String storageKey;

    /**
     * 该版本技能工作区相对路径
     */
    private String localPath;

    /**
     * 该版本包字节大小
     */
    private Long packageSize;

    /**
     * 该版本包内文件数量
     */
    private Integer fileCount;

    /**
     * 就绪状态
     */
    private ConfigReadiness readiness;

    /**
     * 编辑乐观锁修订号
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
}
