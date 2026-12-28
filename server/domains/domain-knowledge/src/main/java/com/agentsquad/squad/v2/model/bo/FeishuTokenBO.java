package com.agentsquad.squad.v2.model.bo;

import lombok.AllArgsConstructor;
import lombok.Getter;

/**
 * 飞书来源令牌
 * <p>
 * 保存从链接解析出的对象令牌和调用接口所需的对象类型。
 */
@Getter
@AllArgsConstructor
public class FeishuTokenBO {
    private String value;
    private String objType;
}
