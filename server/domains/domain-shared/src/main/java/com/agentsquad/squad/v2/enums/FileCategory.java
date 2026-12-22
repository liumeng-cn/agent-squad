package com.agentsquad.squad.v2.enums;

import com.agentsquad.squad.common.enums.ApiCode;
import com.agentsquad.squad.common.exceptions.BusinessException;
import lombok.Getter;

/**
 * 聊天文件类型
 * <p>
 * 用于企业文件策略与聊天文件登记，按媒体类别区分处理规则与展示方式。
 */
@Getter
public enum FileCategory {
    IMAGE("图片"),
    DOCUMENT("文档"),
    AUDIO("音频"),
    VIDEO("视频");

    private final String desc;

    FileCategory(String desc) {
        this.desc = desc;
    }

    /**
     * 按编码解析文件类型
     */
    public static FileCategory fromCode(String code) {
        for (FileCategory category : values()) {
            if (category.name().equals(code)) {
                return category;
            }
        }
        throw new BusinessException(ApiCode.BAD_REQUEST, "未知的文件类型：" + code);
    }
}
