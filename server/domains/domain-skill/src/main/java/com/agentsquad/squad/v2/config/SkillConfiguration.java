package com.agentsquad.squad.v2.config;

import com.agentsquad.squad.v2.config.properties.SkillProperties;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Configuration;

/**
 * 技能包运行配置
 * <p>
 * 注册技能包工作区、上传体积与工具文档长度配置，供技能安装与文档工具使用。
 */
@Configuration
@EnableConfigurationProperties(SkillProperties.class)
public class SkillConfiguration {
}
