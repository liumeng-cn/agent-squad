package com.agentsquad.squad.utils;

import com.agentsquad.squad.enums.AgentType;
import com.agentsquad.squad.enums.ToolType;

/**
 * 配置组件编码生成器
 * <p>
 * 统一委托给 {@link ResourceCodeGenerator} 按「类型编码简称 + yyyyMMdd + 3位当日递增序号」（无连接符）生成编码。
 */
public final class ConfigCodeGenerator {
    private ConfigCodeGenerator() {
    }

    /**
     * 生成当日 MCP 编码前缀（如 MCP20261230）
     */
    public static String mcpServerPrefix() {
        return ResourceCodeGenerator.mcpServerPrefix();
    }

    /**
     * 生成当日模型编码前缀（如 MDL20261230）
     */
    public static String modelPrefix() {
        return ResourceCodeGenerator.modelPrefix();
    }

    /**
     * 生成当日工具编码前缀（如 TOOLH20261230）
     */
    public static String toolPrefix(ToolType type) {
        return switch (type) {
            case BUILTIN -> ResourceCodeGenerator.builtinToolPrefix();
            case HTTP -> ResourceCodeGenerator.httpToolPrefix();
            case MCP -> ResourceCodeGenerator.mcpToolPrefix();
        };
    }

    /**
     * 生成当日 Agent 编码前缀（如 AGTM20261230）
     */
    public static String agentPrefix(AgentType type) {
        return type == AgentType.MASTER
                ? ResourceCodeGenerator.masterAgentPrefix()
                : ResourceCodeGenerator.subAgentPrefix();
    }

    /**
     * 根据当日已有最大编码计算下一个规整编码
     */
    public static String nextCode(String prefix, String latestCode, int retryOffset) {
        return ResourceCodeGenerator.nextCode(prefix, latestCode, retryOffset);
    }
}
