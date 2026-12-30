package com.agentsquad.squad.enums;

import com.agentsquad.squad.common.enums.ApiCode;
import com.agentsquad.squad.common.exceptions.BusinessException;
import lombok.Getter;

/**
 * 知识库实体关系可信度
 * <p>
 * 区分经文档核实的主关系、画板连线等参考关系以及待核实推断关系。
 */
@Getter
public enum KnowledgeRelationVerification {
    VERIFIED("VERIFIED", "已核实"),
    REFERENCE("REFERENCE", "参考级"),
    UNVERIFIED("UNVERIFIED", "待核实");

    private final String code;

    private final String desc;

    KnowledgeRelationVerification(String code, String desc) {
        this.code = code;
        this.desc = desc;
    }

    /**
     * 按编码解析关系可信度
     */
    public static KnowledgeRelationVerification fromCode(String code) {
        if (code == null || code.isBlank()) {
            return VERIFIED;
        }
        for (KnowledgeRelationVerification value : values()) {
            if (value.code.equals(code)) {
                return value;
            }
        }
        throw new BusinessException(ApiCode.BAD_REQUEST, "未知的实体关系可信度：" + code);
    }
}
