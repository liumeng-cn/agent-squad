package com.agentsquad.squad.v2.model.vo;

import com.agentsquad.squad.v2.enums.ConfigReadiness;
import lombok.Data;

import java.time.Instant;

/**
 * 技能版本视图
 * <p>
 * 供版本历史与发布依赖检查展示定格后的技能信息。
 */
@Data
public class SkillVersionVO {
    private String skillVersionId;

    private String skillId;

    private Integer versionNo;

    private String title;

    private String description;

    private String entryFile;

    private Long packageSize;

    private Integer fileCount;

    private ConfigReadiness readiness;

    private Instant createTime;
}
