package com.agentsquad.squad.v2.file;

/**
 * 聊天文件常量
 * <p>
 * 定义多模态水合链路共用的地址前缀、运行时上下文键与元数据键。
 */
public final class ChatFileConstants {
    /**
     * 进入模型消息的虚拟文件地址前缀，水合中间件据此解析本地文件
     */
    public static final String FILE_URL_PREFIX = "squad-file://";

    /**
     * 运行时上下文中携带的企业业务ID键
     */
    public static final String CONTEXT_TENANT_ID = "squad.file.tenantId";

    /**
     * 运行时上下文中携带的模型多模态参数键
     */
    public static final String CONTEXT_MODEL_MULTIMODAL_PARAMS = "squad.file.multimodalParams";

    /**
     * 文件元数据中的图片宽度键
     */
    public static final String META_WIDTH = "width";

    /**
     * 文件元数据中的图片高度键
     */
    public static final String META_HEIGHT = "height";

    /**
     * 文件元数据中的图片总像素键
     */
    public static final String META_PIXELS = "pixels";

    /**
     * 多轮对话中超出单次图片上限的历史图片占位文本
     */
    public static final String HISTORY_IMAGE_PLACEHOLDER = "[历史图片: %s]";

    /**
     * 水合失败时的图片占位文本
     */
    public static final String UNAVAILABLE_IMAGE_PLACEHOLDER = "[图片不可用: %s]";

    private ChatFileConstants() {
    }
}
