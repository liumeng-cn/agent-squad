package com.agentsquad.squad.user.server.config.properties;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;

import java.util.List;

/**
 * 用户服务配置
 * <p>
 * 所属user/user-server模块，按明确职责维护用户身份与数据边界。
 */
@Data
@ConfigurationProperties("agentsquad.user")
public class UserProperties {
    /**
     * 当前测试流程验证码
     */
    private String verificationCode = "8888";
    /**
     * 网关内部身份验签密钥
     */
    private String identityKey;
    /**
     * V2 管理接口资源分组白名单
     */
    private List<String> v2ManagementGroups = List.of(
            "/models", "/agents", "/tools", "/mcp-servers", "/tenant-config",
            "/knowledges", "/knowledge-docs", "/knowledge-segments", "/knowledge-index",
            "/skills", "/model-call-monitor"
    );
}
