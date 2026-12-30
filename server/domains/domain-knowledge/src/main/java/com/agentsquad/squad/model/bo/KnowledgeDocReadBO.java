package com.agentsquad.squad.model.bo;

import lombok.Data;

import java.util.ArrayList;
import java.util.List;

/**
 * 知识库文档按需读取结果
 * <p>
 * 携带正文切片（支持按章节或分页）、标题大纲、摘要与来源链接，供 Agent 下钻查阅。
 */
@Data
public class KnowledgeDocReadBO {
    /**
     * 文档业务ID
     */
    private String docId;

    /**
     * 所属知识库业务ID
     */
    private String knowledgeId;

    /**
     * 文档名称
     */
    private String name;

    /**
     * 文档角色编码
     */
    private String docRole;

    /**
     * 文档来源键
     */
    private String sourceKey;

    /**
     * 来源链接
     */
    private String sourceUrl;

    /**
     * 精炼摘要
     */
    private String summary;

    /**
     * 标题大纲列表
     */
    private List<String> headings = new ArrayList<>();

    /**
     * 实际返回的正文片段
     */
    private String content;

    /**
     * 正文总字符数
     */
    private int totalLength;

    /**
     * 本次返回起始偏移
     */
    private int offset;

    /**
     * 是否还有后续正文
     */
    private boolean hasMore;
}
