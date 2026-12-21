package com.agentsquad.squad.v2.dto;

import com.agentsquad.squad.v2.enums.VectorStoreProvider;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.util.Map;

/**
 * 向量库保存请求
 * <p>
 * 新增与编辑统一提交，密码留空表示沿用已存值；扩展配置按供应商专属键传入。
 */
@Data
public class VectorStoreSaveDTO {
    /**
     * 编辑时的预期修订号，新增时为空
     */
    @PositiveOrZero
    private Long revision;

    /**
     * 归属企业业务ID，为空归属当前企业
     */
    private Long tenantId;

    /**
     * 后台展示名称
     */
    @NotBlank
    @Size(max = 120)
    private String storeName;

    /**
     * 向量库供应商
     */
    @NotNull
    private VectorStoreProvider provider;

    /**
     * 服务地址
     */
    @Size(max = 255)
    private String host = "";

    /**
     * 服务端口
     */
    @Min(1)
    @Max(65535)
    private Integer port;

    /**
     * 连接用户名
     */
    @Size(max = 120)
    private String username = "";

    /**
     * 连接密码，编辑时为空表示沿用
     */
    @Size(max = 512)
    private String password;

    /**
     * 数据库名称
     */
    @Size(max = 120)
    private String databaseName = "";

    /**
     * 表名或集合名
     */
    @Size(max = 255)
    private String tableName = "";

    /**
     * 向量维数
     */
    @Positive
    private Integer dimension;

    /**
     * 供应商专属扩展配置
     */
    private Map<String, Object> configJson;
}
