package com.agentsquad.squad.v2.enums;

import com.agentsquad.squad.common.enums.ApiCode;
import com.agentsquad.squad.common.exceptions.BusinessException;
import lombok.Getter;

/**
 * 模型供应商
 * <p>
 * 统一按 OpenAI 兼容协议接入；defaultBaseUrl 为新增模型时预填的默认接口地址，允许按实际部署覆盖。
 */
@Getter
public enum ModelProvider {
    LM_STUDIO("LM_STUDIO", "LM Studio", "http://127.0.0.1:1234/v1"),
    OPENAI_COMPATIBLE("OPENAI_COMPATIBLE", "OpenAI 兼容", "https://api.openai.com/v1"),
    DEEPSEEK("DEEPSEEK", "DeepSeek", "https://api.deepseek.com/v1"),
    DASHSCOPE("DASHSCOPE", "通义千问 (DashScope)", "https://dashscope.aliyuncs.com/compatible-mode/v1"),
    OLLAMA("OLLAMA", "Ollama", "http://127.0.0.1:11434/v1"),
    ZHIPU("ZHIPU", "智谱 GLM", "https://open.bigmodel.cn/api/paas/v4"),
    MOONSHOT("MOONSHOT", "月之暗面 (Kimi)", "https://api.moonshot.cn/v1");

    private final String code;

    private final String desc;

    private final String defaultBaseUrl;

    ModelProvider(String code, String desc, String defaultBaseUrl) {
        this.code = code;
        this.desc = desc;
        this.defaultBaseUrl = defaultBaseUrl;
    }

    /**
     * 按编码解析供应商
     */
    public static ModelProvider fromCode(String code) {
        for (ModelProvider provider : values()) {
            if (provider.code.equals(code)) {
                return provider;
            }
        }
        throw new BusinessException(ApiCode.BAD_REQUEST, "未知的模型供应商：" + code);
    }
}