package com.agentsquad.squad.v2.config.properties;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * 技能包配置
 * <p>
 * 控制技能包工作区根目录、上传体积上限与单技能工具文档返回长度。
 */
@Data
@ConfigurationProperties(prefix = "agentsquad.v2.skill")
public class SkillProperties {
    /**
     * 技能工作区根目录
     */
    private String workspaceDir = "${user.home}/.agent-squad/skills";

    /**
     * 技能包上传大小上限字节数
     */
    private long maxPackageSize = 52428800L;

    /**
     * 技能文档返回给模型的最大字符数
     */
    private int maxDocumentChars = 32768;
}
