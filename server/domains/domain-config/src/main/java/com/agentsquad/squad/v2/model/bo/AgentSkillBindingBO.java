package com.agentsquad.squad.v2.model.bo;

import lombok.Data;

/**
 * Agent 版本关联的技能查询结果
 */
@Data
public class AgentSkillBindingBO {
    private Long skillId;

    private Long tenantId;

    private String skillCode;

    private String title;

    private String description;

    private String entryFile;

    private Long skillVersionId;

    private Integer versionNo;

    private boolean usable;

    private String unusableReason;
}
