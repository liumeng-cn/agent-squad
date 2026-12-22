package com.agentsquad.squad.v2.enums;

import com.agentsquad.squad.common.enums.ApiCode;
import com.agentsquad.squad.common.exceptions.BusinessException;
import lombok.Getter;

/**
 * 知识库文档节点类型
 * <p>
 * 区分上传文件、目录、外部链接与直接录入的文本，索引流程只处理文件或文本节点。
 */
@Getter
public enum KnowledgeDocType {
    FILE("FILE", "文件"),
    FOLDER("FOLDER", "目录"),
    URL("URL", "链接"),
    TEXT("TEXT", "文本");

    private final String code;

    private final String desc;

    KnowledgeDocType(String code, String desc) {
        this.code = code;
        this.desc = desc;
    }

    /**
     * 按编码解析节点类型
     */
    public static KnowledgeDocType fromCode(String code) {
        for (KnowledgeDocType type : values()) {
            if (type.code.equals(code)) {
                return type;
            }
        }
        throw new BusinessException(ApiCode.BAD_REQUEST, "未知的知识库节点类型：" + code);
    }
}
