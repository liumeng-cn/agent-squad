package com.agentsquad.squad.v2.model.vo;

import com.agentsquad.squad.v2.enums.ConfigReadiness;
import lombok.Data;

import java.time.Instant;

/**
 * 技能管理视图
 * <p>
 * 展示技能标识、包信息与最新版本指针，不返回包内文件二进制。
 */
@Data
public class SkillVO {
    private String skillId;

    private String tenantId;

    private String skillCode;

    private String title;

    private String description;

    private String license;

    private String tags;

    private String entryFile;

    private Long packageSize;

    private Integer fileCount;

    private String packageFilename;

    private String localPath;

    private String latestVersionId;

    private Integer latestVersionNo;

    private ConfigReadiness latestReadiness;

    private Boolean enabled;

    private Long revision;

    private Instant createTime;

    private Instant lastUpdateTime;
}
