package com.agentsquad.squad.enums;

import com.agentsquad.squad.common.enums.ApiCode;
import com.agentsquad.squad.common.exceptions.BusinessException;
import lombok.Getter;

/**
 * 知识库文档渐进式披露角色
 * <p>
 * 区分入口导航、业务全景、主题汇总、详情文档、实体本体与参考证据，支持按层披露与定向检索。
 */
@Getter
public enum KnowledgeDocRole {
    INDEX("INDEX", "入口导航"),
    OVERVIEW("OVERVIEW", "业务全景"),
    TOPIC("TOPIC", "主题汇总"),
    DETAIL("DETAIL", "详情文档"),
    ONTOLOGY("ONTOLOGY", "实体本体"),
    REFERENCE("REFERENCE", "参考证据"),
    GENERAL("GENERAL", "通用文档");

    private final String code;

    private final String desc;

    KnowledgeDocRole(String code, String desc) {
        this.code = code;
        this.desc = desc;
    }

    /**
     * 按编码解析文档角色
     */
    public static KnowledgeDocRole fromCode(String code) {
        if (code == null || code.isBlank()) {
            return GENERAL;
        }
        for (KnowledgeDocRole role : values()) {
            if (role.code.equals(code)) {
                return role;
            }
        }
        throw new BusinessException(ApiCode.BAD_REQUEST, "未知的知识库文档角色：" + code);
    }
}
