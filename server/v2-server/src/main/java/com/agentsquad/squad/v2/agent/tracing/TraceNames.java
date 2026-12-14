package com.agentsquad.squad.v2.agent.tracing;

/**
 * 一次用户发送对应一条 trace 的展示名与上下文传递
 * <p>
 * Agent 名只说明归属，无法区分同一 Agent 的不同请求；trace 名额外带上本次交互标识短码，
 * 完整标识写入 observation metadata 供精确检索。所有构造规则集中于此，保证 HTTP 根 Span
 * 与 Agent 子树写出的名字完全一致。
 */
public final class TraceNames {
    /**
     * RuntimeContext 中预置的本次请求 trace 名；middleware 首次写入内部键后逐层继承。
     */
    public static final String REQUEST_NAME_KEY = "agentsquad.tracing.request.name";
    /**
     * RuntimeContext 中携带的完整 interactionId，用于写入各 Span 的元数据。
     */
    public static final String INTERACTION_KEY = "agentsquad.tracing.request.interactionId";

    private static final int SHORT_ID_LENGTH = 8;
    /**
     * 短于等于该长度的交互标识原样保留，避免把短 ID 截掉尾字符。
     */
    private static final int FULL_ID_MAX_LENGTH = 12;
    private static final String SEPARATOR = " - ";

    private TraceNames() {
    }

    /**
     * 「Agent 名 - 交互短码」；无交互标识时退回 Agent 名，兼顾非聊天提交入口。
     */
    public static String of(String agentName, String interactionId) {
        String suffix = shortId(interactionId);
        if (agentName == null || agentName.isBlank()) {
            return suffix;
        }
        return suffix.isEmpty() ? agentName.trim() : agentName.trim() + SEPARATOR + suffix;
    }

    private static String shortId(String interactionId) {
        if (interactionId == null || interactionId.isBlank()) {
            return "";
        }
        String value = interactionId.trim();
        return value.length() <= FULL_ID_MAX_LENGTH ? value : value.substring(0, SHORT_ID_LENGTH);
    }
}
