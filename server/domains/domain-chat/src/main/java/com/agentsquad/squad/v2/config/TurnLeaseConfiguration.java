package com.agentsquad.squad.v2.config;

import com.agentsquad.squad.v2.config.properties.TurnLeaseProperties;
import com.agentsquad.squad.v2.utils.TurnLeaseLuaScripts;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.data.redis.core.script.RedisScript;

/**
 * 分布式 Turn 租约配置
 * <p>
 * 绑定租约参数并注册快路径的原子脚本；Redis 模板沿用 Spring Boot 自动配置。
 */
@Configuration
@EnableConfigurationProperties(TurnLeaseProperties.class)
public class TurnLeaseConfiguration {

    /**
     * 围栏匹配才续租的原子脚本
     */
    @Bean
    public RedisScript<Long> turnLeaseHeartbeatScript() {
        DefaultRedisScript<Long> script = new DefaultRedisScript<>();
        script.setScriptText(TurnLeaseLuaScripts.HEARTBEAT);
        script.setResultType(Long.class);
        return script;
    }

    /**
     * 围栏匹配才释放快路径的原子脚本
     */
    @Bean
    public RedisScript<Long> turnLeaseReleaseScript() {
        DefaultRedisScript<Long> script = new DefaultRedisScript<>();
        script.setScriptText(TurnLeaseLuaScripts.RELEASE);
        script.setResultType(Long.class);
        return script;
    }
}
