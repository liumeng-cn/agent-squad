package com.agentsquad.squad.utils;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;

/**
 * 全平台统一资源编码生成器
 * <p>
 * 统一按「类型编码简称 + yyyyMMdd + 3位当日递增序号」（无连接符）生成不可变业务编码，
 * 例如 MDL20261230001、MCP20261230001、TOOLH20261230001、TOOLM20261230001、
 * AGTM20261230001、AGTS20261230001、KB20261230001、SKL20261230001。
 */
public final class ResourceCodeGenerator {
    private static final DateTimeFormatter DATE_FORMAT = DateTimeFormatter.BASIC_ISO_DATE;

    private ResourceCodeGenerator() {
    }

    /**
     * 生成当日模型编码前缀（如 MDL20261230）
     */
    public static String modelPrefix() {
        return dailyPrefix("MDL");
    }

    /**
     * 生成当日 MCP 服务编码前缀（如 MCP20261230）
     */
    public static String mcpServerPrefix() {
        return dailyPrefix("MCP");
    }

    /**
     * 生成当日 HTTP 工具编码前缀（如 TOOLH20261230）
     */
    public static String httpToolPrefix() {
        return dailyPrefix("TOOLH");
    }

    /**
     * 生成当日 MCP 工具编码前缀（如 TOOLM20261230）
     */
    public static String mcpToolPrefix() {
        return dailyPrefix("TOOLM");
    }

    /**
     * 生成当日内置工具编码前缀（如 TOOLB20261230）
     */
    public static String builtinToolPrefix() {
        return dailyPrefix("TOOLB");
    }

    /**
     * 生成当日主 Agent 编码前缀（如 AGTM20261230）
     */
    public static String masterAgentPrefix() {
        return dailyPrefix("AGTM");
    }

    /**
     * 生成当日子 Agent 编码前缀（如 AGTS20261230）
     */
    public static String subAgentPrefix() {
        return dailyPrefix("AGTS");
    }

    /**
     * 生成当日知识库编码前缀（如 KB20261230）
     */
    public static String knowledgePrefix() {
        return dailyPrefix("KB");
    }

    /**
     * 生成当日技能编码前缀（如 SKL20261230）
     */
    public static String skillPrefix() {
        return dailyPrefix("SKL");
    }

    /**
     * 根据当日已有最大编码计算下一个规整编码
     */
    public static String nextCode(String prefix, String latestCode, int retryOffset) {
        int currentSeq = parseSequence(prefix, latestCode);
        int nextSeq = currentSeq + 1 + retryOffset;
        return prefix + String.format("%03d", nextSeq);
    }

    private static String dailyPrefix(String typePrefix) {
        return typePrefix + LocalDate.now().format(DATE_FORMAT);
    }

    private static int parseSequence(String prefix, String latestCode) {
        if (latestCode == null || !latestCode.startsWith(prefix)) {
            return 0;
        }
        String suffix = latestCode.substring(prefix.length());
        try {
            return Integer.parseInt(suffix);
        } catch (NumberFormatException ignored) {
            return 0;
        }
    }
}
