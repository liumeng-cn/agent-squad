package com.agentsquad.squad.v2.model.bo;

import lombok.Data;

/**
 * 已定格的技能运行时装配规格
 * <p>
 * 承载单个技能在 Master 发布快照中的业务标识、定格版本与摘要说明，供模型渐进式按需读取文档。
 */
@Data
public class CompiledSkillSpecBO {
    private Long skillId;

    private Long skillVersionId;

    private String skillCode;

    private String title;

    private String description;

    private String entryFile;
}
