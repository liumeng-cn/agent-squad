package com.agentsquad.squad.v2.po;

import com.agentsquad.squad.v2.config.JsonbTypeHandler;
import com.agentsquad.squad.v2.enums.ConfigReadiness;
import com.agentsquad.squad.v2.enums.ConfigStatus;
import com.agentsquad.squad.v2.enums.VectorStoreProvider;
import com.baomidou.mybatisplus.annotation.FieldStrategy;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.Instant;
import java.util.Map;

/**
 * 向量库连接配置
 * <p>
 * 映射 sq_vector_store，维护外部向量存储的连接参数、就绪状态与逻辑删除标记，密码不进入任何对外视图。
 */
@Data
@TableName(value = "sq_vector_store", schema = "squad_chat", autoResultMap = true)
public class VectorStorePO {
    /**
     * 内部存储主键
     */
    @TableId(type = IdType.AUTO)
    private Long id;

    /**
     * 归属企业业务ID
     */
    private Long tenantId = 100001L;

    /**
     * 向量库业务ID
     */
    private Long vectorStoreId;

    /**
     * 向量库唯一编码
     */
    private String storeCode;

    /**
     * 后台展示名称
     */
    private String storeName;

    /**
     * 向量库供应商
     */
    private VectorStoreProvider provider;

    /**
     * 服务地址
     */
    private String host;

    /**
     * 服务端口
     */
    private Integer port;

    /**
     * 连接用户名
     */
    private String username;

    /**
     * 连接密码，接口不回显
     */
    private String password;

    /**
     * 数据库名称
     */
    private String databaseName;

    /**
     * 表名或集合名
     */
    private String tableName;

    /**
     * 向量维数
     */
    private Integer dimension;

    /**
     * 供应商专属扩展配置
     */
    @TableField(typeHandler = JsonbTypeHandler.class)
    private Map<String, Object> configJson;

    /**
     * 启停状态
     */
    private ConfigStatus status;

    /**
     * 就绪状态
     */
    private ConfigReadiness readiness;

    /**
     * 编辑乐观锁修订号
     */
    private Long revision;

    /**
     * 创建人ID
     */
    private Long creatorId;

    /**
     * 创建人姓名
     */
    private String creatorName;

    /**
     * 创建时间，由数据库填充
     */
    @TableField(insertStrategy = FieldStrategy.NEVER)
    private Instant createTime;

    /**
     * 最后更新人ID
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
