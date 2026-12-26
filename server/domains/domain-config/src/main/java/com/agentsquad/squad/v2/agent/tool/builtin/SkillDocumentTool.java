package com.agentsquad.squad.v2.agent.tool.builtin;

import com.agentsquad.squad.v2.service.SkillService;
import io.agentscope.core.tool.Tool;
import io.agentscope.core.tool.ToolParam;

import java.util.Map;

/**
 * 技能文档工具
 * <p>
 * 借鉴 SKILL.md 渐进式披露模式：调用后按显式企业标识与发布定格版本从文件存储读取技能标准指令文档，
 * 由模型按文档内容继续执行；传入包内相对路径可读取 references 等附加文档。
 */
public class SkillDocumentTool {
    public static final String NAME = "skill_document";

    private final SkillService skillService;
    private final Long boundTenantId;
    private final Map<String, String> boundSkillStorageKeys;

    public SkillDocumentTool(SkillService skillService) {
        this(skillService, null, Map.of());
    }

    public SkillDocumentTool(SkillService skillService, Long tenantId, Map<String, String> boundSkillStorageKeys) {
        this.skillService = skillService;
        this.boundTenantId = tenantId;
        this.boundSkillStorageKeys = boundSkillStorageKeys == null ? Map.of() : Map.copyOf(boundSkillStorageKeys);
    }

    /**
     * 读取技能文档
     */
    @Tool(name = NAME, description = "读取已挂载技能的标准指令文档。需要按特定技能流程执行任务时先调用本工具获取指令。",
            readOnly = true)
    public String read(
            @ToolParam(name = "skill_code", description = "技能标识，取自已挂载技能清单中的 skill_code") String skillCode,
            @ToolParam(name = "path", description = "可选：技能包内相对路径，留空返回 SKILL.md 主文档，传目录返回文件清单",
                    required = false) String path) {
        try {
            if (boundTenantId != null) {
                String frozenStorageKey = boundSkillStorageKeys.get(skillCode);
                if (frozenStorageKey != null) {
                    return skillService.readDocumentByStorageKey(boundTenantId, frozenStorageKey, path, true);
                }
                if (!boundSkillStorageKeys.isEmpty()) {
                    return "技能未挂载到当前智能体：" + skillCode;
                }
                return skillService.readDocumentForTenant(boundTenantId, skillCode, path);
            }
            return skillService.readDocument(skillCode, path, null);
        } catch (RuntimeException failure) {
            return "技能文档读取失败：" + failure.getMessage();
        }
    }
}
