package com.agentsquad.squad.agent.tool.builtin;

import com.agentsquad.squad.agent.tool.EventTestTool;
import com.agentsquad.squad.model.bo.AgentReleaseKnowledgeBO;
import com.agentsquad.squad.model.bo.BuiltinToolBO;
import com.agentsquad.squad.service.KnowledgeProgressiveService;
import com.agentsquad.squad.service.KnowledgeSearchService;
import com.agentsquad.squad.service.SkillService;
import io.agentscope.core.tool.AgentTool;
import io.agentscope.core.tool.Toolkit;
import jakarta.annotation.PostConstruct;
import jakarta.annotation.Resource;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;

/**
 * 内置工具登记表
 * <p>
 * 登记可被配置化引用的代码实现，实现标识与 SDK 注解中的工具名一致；ask_user 属于平台默认能力，不在此登记。
 * 默认定义从 SDK 解析出的工具描述中读取，保证配置页展示的参数与实际实现一致。
 */
@Component
public class BuiltinToolRegistry {
    private final Map<String, Supplier<Object>> implementations = new LinkedHashMap<>();

    @Resource
    private KnowledgeSearchService knowledgeSearchService;

    @Resource
    private KnowledgeProgressiveService knowledgeProgressiveService;

    @Resource
    private SkillService skillService;

    public BuiltinToolRegistry() {
        implementations.put(CurrentTimeTool.NAME, CurrentTimeTool::new);
        implementations.put("test_event_tool", EventTestTool::new);
    }

    /**
     * 登记依赖业务服务的知识库与技能工具
     * <p>
     * 依赖注入完成后再登记，保证每次创建拿到的是同一个服务实例。
     */
    @PostConstruct
    public void registerBusinessTools() {
        implementations.put(KnowledgeSearchTool.NAME,
                () -> new KnowledgeSearchTool(knowledgeSearchService));
        implementations.put(SkillDocumentTool.NAME,
                () -> new SkillDocumentTool(skillService));
    }

    /**
     * 列出内置实现
     */
    public List<BuiltinToolBO> list() {
        return implementations.keySet().stream().map(this::describe).toList();
    }

    /**
     * 查询内置实现定义
     *
     * @return 未登记时返回 null
     */
    public BuiltinToolBO find(String implementationKey) {
        if (implementationKey == null || !implementations.containsKey(implementationKey)) {
            return null;
        }
        return describe(implementationKey);
    }

    /**
     * 创建内置工具实例
     * <p>
     * 每次返回新实例，工具名称仍为实现标识，由调用方按配置包装模型可见名称。
     */
    public AgentTool create(String implementationKey) {
        Supplier<Object> supplier = implementations.get(implementationKey);
        if (supplier == null) {
            throw new IllegalArgumentException("内置工具实现不存在：" + implementationKey);
        }
        Toolkit toolkit = new Toolkit();
        toolkit.registerTool(supplier.get());
        return toolkit.getTool(implementationKey);
    }

    /**
     * 创建发布检索工具
     *
     * 检索范围仅来源于所属Agent的发布快照，异步执行显式携带租户。
     */
    public AgentTool createKnowledgeTool(long tenantId,
            List<AgentReleaseKnowledgeBO> scopes) {
        Toolkit toolkit = new Toolkit();
        toolkit.registerTool(new ReleaseKnowledgeSearchTool(knowledgeSearchService, tenantId, scopes));
        return toolkit.getTool(KnowledgeSearchTool.NAME);
    }

    /**
     * 创建发布范围渐进式知识库工具组
     * <p>
     * 包含混合检索、导航大纲、按需读取原文与实体关系探索四个只读工具，统一受发布快照范围约束。
     */
    public List<AgentTool> createKnowledgeTools(long tenantId, List<AgentReleaseKnowledgeBO> scopes) {
        Toolkit toolkit = new Toolkit();
        toolkit.registerTool(new ReleaseKnowledgeSearchTool(knowledgeSearchService, tenantId, scopes));
        toolkit.registerTool(new ReleaseKnowledgeOutlineTool(knowledgeProgressiveService, tenantId, scopes));
        toolkit.registerTool(new ReleaseKnowledgeReadTool(knowledgeProgressiveService, tenantId, scopes));
        toolkit.registerTool(new ReleaseKnowledgeRelationTool(knowledgeProgressiveService, tenantId, scopes));
        List<AgentTool> tools = new ArrayList<>(4);
        tools.add(toolkit.getTool(KnowledgeSearchTool.NAME));
        tools.add(toolkit.getTool(ReleaseKnowledgeOutlineTool.NAME));
        tools.add(toolkit.getTool(ReleaseKnowledgeReadTool.NAME));
        tools.add(toolkit.getTool(ReleaseKnowledgeRelationTool.NAME));
        return tools;
    }

    private BuiltinToolBO describe(String implementationKey) {
        AgentTool tool = create(implementationKey);
        BuiltinToolBO definition = new BuiltinToolBO();
        definition.setImplementationKey(implementationKey);
        definition.setExposedName(tool.getName());
        definition.setDescription(tool.getDescription());
        definition.setInputSchema(tool.getParameters());
        definition.setReadOnly(tool.isReadOnly());
        return definition;
    }
}
