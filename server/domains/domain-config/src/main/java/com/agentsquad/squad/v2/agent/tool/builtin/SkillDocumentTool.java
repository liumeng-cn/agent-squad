package com.agentsquad.squad.v2.agent.tool.builtin;

import com.agentsquad.squad.v2.service.SkillService;
import io.agentscope.core.tool.Tool;
import io.agentscope.core.tool.ToolParam;

/**
 * 技能文档工具
 * <p>
 * 借鉴 SKILL.md 技能包模式：调用后返回技能标准指令文档，由模型按文档内容继续执行；
 * 传入包内相对路径可读取 references 等附加文档。
 */
public class SkillDocumentTool {
    public static final String NAME = "skill_document";

    private final SkillService skillService;

    public SkillDocumentTool(SkillService skillService) {
        this.skillService = skillService;
    }

    /**
     * 读取技能文档
     */
    @Tool(name = NAME, description = "读取已安装技能的标准指令文档。需要按特定技能流程执行任务时先调用本工具获取指令。",
            readOnly = true)
    public String read(
            @ToolParam(name = "skill_code", description = "技能标识，取自技能管理页的编码") String skillCode,
            @ToolParam(name = "path", description = "可选：技能包内相对路径，留空返回 SKILL.md 主文档，传目录返回文件清单",
                    required = false) String path) {
        try {
            return skillService.readDocument(skillCode, path);
        } catch (RuntimeException failure) {
            return "技能文档读取失败：" + failure.getMessage();
        }
    }
}
