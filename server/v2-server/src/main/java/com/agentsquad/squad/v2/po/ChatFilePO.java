package com.agentsquad.squad.v2.po;

import com.agentsquad.squad.v2.config.JsonbTypeHandler;
import com.agentsquad.squad.v2.enums.ChatFileStatus;
import com.agentsquad.squad.v2.enums.FileCategory;
import com.baomidou.mybatisplus.annotation.FieldStrategy;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.Instant;
import java.util.Map;

/**
 * 聊天文件登记
 * <p>
 * 映射 sq_chat_file，记录文件归属、类型、大小、摘要与存储位置；
 * 文件内容本身存放在存储适配器，本表只保存元数据与状态。
 */
@Data
@TableName(value = "sq_chat_file", schema = "squad_chat", autoResultMap = true)
public class ChatFilePO {
    /**
     * 内部存储主键，不对外暴露
     */
    @TableId(type = IdType.AUTO)
    private Long id;

    /**
     * 归属企业业务ID
     */
    private Long tenantId = 100001L;

    /**
     * 文件业务ID
     */
    private String fileId;

    /**
     * 上传用户业务ID
     */
    private Long userId;

    /**
     * 绑定对话ID，TEMP 状态可为空
     */
    private String convId;

    /**
     * 上传时的原生会话ID
     */
    private String sessionId;

    /**
     * 上传时的交互ID
     */
    private String interactionId;

    /**
     * 文件类型
     */
    private FileCategory category;

    /**
     * 原始文件名
     */
    private String originalName;

    /**
     * 文件扩展名，不含点，统一小写
     */
    private String extension;

    /**
     * 按文件内容识别的 MIME 类型
     */
    private String mimeType;

    /**
     * 文件字节大小
     */
    private Long sizeBytes;

    /**
     * 文件内容 SHA256 摘要
     */
    private String sha256;

    /**
     * 附加元数据，如图片宽高
     */
    @TableField(typeHandler = JsonbTypeHandler.class)
    private Map<String, Object> metaJson;

    /**
     * 存储类型，当前仅 LOCAL
     */
    private String storageType;

    /**
     * 存储对象键，本地存储为相对路径
     */
    private String storageKey;

    /**
     * 登记状态
     */
    private ChatFileStatus status;

    /**
     * 过期时间；TEMP 为上传时间加保留时长，BOUND 按企业保留天数计算，0 表示不清理
     */
    private Instant expiresAt;

    /**
     * 登记乐观锁修订号
     */
    private Long revision = 0L;

    /**
     * 创建人业务ID
     */
    private Long creatorId;

    /**
     * 创建人姓名
     */
    private String creatorName;

    /**
     * 创建时间，由数据库默认值填充
     */
    @TableField(insertStrategy = FieldStrategy.NEVER)
    private Instant createTime;

    /**
     * 最后更新人业务ID
     */
    private Long lastUpdaterId;

    /**
     * 最后更新人姓名
     */
    private String lastUpdaterName;

    /**
     * 最后更新时间，由数据库维护
     */
    @TableField(insertStrategy = FieldStrategy.NEVER)
    private Instant lastUpdateTime;

    /**
     * 逻辑删除时间，未删除为空
     */
    private Instant deletedAt;
}
