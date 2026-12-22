package com.agentsquad.squad.v2.model.dto;

import com.agentsquad.squad.v2.enums.KnowledgeDocType;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.util.Map;

/**
 * 知识库文档保存请求
 * <p>
 * 支持目录、文本与链接型节点直接录入；文件型节点由上传接口补齐存储键与大小。
 */
@Data
public class KnowledgeDocSaveDTO {
    /**
     * 编辑时的预期修订号，新增时为空
     */
    @PositiveOrZero
    private Long revision;

    /**
     * 所属知识库业务ID
     */
    @NotNull
    private Long knowledgeId;

    /**
     * 父目录节点业务ID，根节点为空
     */
    private Long parentId;

    /**
     * 文档或目录名称
     */
    @NotBlank
    @Size(max = 255)
    private String name;

    /**
     * 节点类型
     */
    @NotNull
    private KnowledgeDocType docType = KnowledgeDocType.TEXT;

    /**
     * 链接型文档来源地址
     */
    @Size(max = 1000)
    private String sourceUrl = "";

    /**
     * 文本型文档正文
     */
    private String content = "";

    /**
     * 分段与解析配置
     */
    private Map<String, Object> ingestionConfig;
}
