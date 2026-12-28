package com.agentsquad.squad.v2.model.bo;

import lombok.Data;

/**
 * 知识库 AI 加工结果
 * <p>
 * 承载大模型生成的文档摘要与加工后正文，未开启或降级时保留原文。
 */
@Data
public class KnowledgeAiEnrichResultBO {
    private String summary = "";
    private String content = "";
    private boolean enriched;
}
