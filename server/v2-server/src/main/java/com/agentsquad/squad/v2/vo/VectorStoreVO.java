package com.agentsquad.squad.v2.vo;

import com.agentsquad.squad.v2.enums.ConfigReadiness;
import com.agentsquad.squad.v2.enums.ConfigStatus;
import com.agentsquad.squad.v2.enums.VectorStoreProvider;
import lombok.Data;

import java.time.Instant;
import java.util.Map;

/**
 * 向量库管理视图
 * <p>
 * 密码只回显是否配置，不返回明文；其余字段供配置页直接编辑。
 */
@Data
public class VectorStoreVO {
    private String vectorStoreId;

    private String tenantId;

    private String storeCode;

    private String storeName;

    private VectorStoreProvider provider;

    private String providerDesc;

    private String host;

    private Integer port;

    private String usernameMasked;

    private boolean hasPassword;

    private String databaseName;

    private String tableName;

    private Integer dimension;

    private Map<String, Object> configJson;

    private ConfigStatus status;

    private ConfigReadiness readiness;

    private Long revision;

    private Instant createTime;

    private Instant lastUpdateTime;
}
