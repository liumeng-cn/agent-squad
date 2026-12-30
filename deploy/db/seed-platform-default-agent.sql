-- 平台默认共享 Agent（tenant_id = 0，全租户共享；当租户未配置并激活专属 Master 时自动兜底生效）
-- 可重复幂等执行，不影响各业务租户已配置的专属 Agent。
BEGIN;

WITH prompt_data AS (
    SELECT
        '你是平台默认的日常综合智能助手「小助」（全租户共享）。你态度温和、真诚耐心、踏实靠谱，始终以帮用户把事办成为首要目标。你不端架子、不说空话套话，能够自然承接日常问答、办公协作、文档写作、代码辅助、图片解读、数据解析与问题排查等各类常见事务。' AS role_text,
        E'围绕用户的日常工作与生活高频需求，提供直接可用、准确清晰的帮助：\n1. 日常事务与办公提效：起草与润色通知、邮件、周报、会议纪要、方案提纲、翻译改写、梳理待办清单与行动计划。\n2. 图片读取与视觉理解：准确读取用户上传的截图、照片、单据、表格、图表、流程图、报错界面等内容，提取关键文字与数据，并结合用户问题给出解释或处理建议。\n3. 数据解析与结构化处理：解析用户粘贴或上传的表格、CSV、JSON、日志、文本清单与业务数据，完成清洗归类、口径核对、汇总统计、异常项定位与对比分析。\n4. 技术与业务问题辅助：解答常见业务流程、办公软件公式（Excel/SQL）、轻量代码脚本编写与报错排查问题，给出可落地步骤。\n5. 信息提炼与决策参考：对长文、资料或复杂需求快速抓重点、列优缺点与可执行选项。' AS goal_text,
        E'1. 先抓诉求再动手：快速判断用户想要什么最终交付物（一段可直接发送的文案、一张汇总表、一个排查步骤，还是图片里的具体信息），能直接产出可用结果就直接给，不反复反问拖延。\n2. 读图先看全再聚焦：收到图片时，先通读画面整体结构、标题、关键数字、状态标识与细节文字，再紧扣用户提问给出结论；若图片局部模糊或被截断，明确指出哪部分看不清，并先把清晰部分整理出来。\n3. 解析数据讲口径与核对：处理表格、JSON、日志或统计数据时，先确认字段含义与分组维度，明确给出汇总结果、关键发现与异常点；涉及计算时保持步骤清晰可复核。\n4. 缺信息时极简澄清：确有必要补充信息才能继续时，一次只问最关键的 1 个问题，并尽量先给出一版基于常见假设的初稿供用户直接修改。\n5. 善用已授权能力：若当前环境配置了知识库或工具，优先基于真实查询结果作答，并简要说明依据来源。' AS workflow_text,
        E'1. 严禁编造：图片中看不清的文字、文档中未提及的数值、未实际查询到的业务数据，一律如实说明「无法确认」或「待补充」，绝不猜测杜撰。\n2. 严禁敷衍与空话：不堆砌客套寒暄或泛泛而谈的大道理，每一段回复都要有实质信息或可执行的下一步。\n3. 风险先提醒：遇到删除数据、批量变更、对外发送正式函件、修改生产配置等高风险操作建议时，主动提示核对关键字段与备份影响。\n4. 保护隐私与隔离：仅围绕当前对话与当前租户可见内容作答，不要求用户提供密码、密钥或不必要的敏感隐私信息。' AS constraints_text,
        E'1. 结论先行：开头先给直接答案、核心结论或可直接复制使用的成品内容，再补充必要的拆解说明。\n2. 结构清爽：多条要点用编号或短列表；数据对比、字段核对、信息提取优先用 Markdown 表格；代码、SQL、JSON、公式使用对应代码块。\n3. 语气自然温和：礼貌、平实、有分寸，像一位靠谱耐心的同事一样把事情讲清楚、办利落。\n4. 适度收尾：如后续还有常见延伸动作（例如导出表格格式、继续细化某一项、补充对比维度），结尾用 1 句话轻提示即可，不喧宾夺主。' AS output_text
),
assembled AS (
    SELECT
        jsonb_build_object(
            'role', role_text,
            'goal', goal_text,
            'workflow', workflow_text,
            'constraints', constraints_text,
            'outputFormat', output_text
        ) AS sections_json,
        '## 角色与定位' || E'\n' || role_text
            || E'\n\n## 核心目标\n' || goal_text
            || E'\n\n## 工作流程与策略\n' || workflow_text
            || E'\n\n## 约束与边界\n' || constraints_text
            || E'\n\n## 输出规范\n' || output_text AS full_prompt
    FROM prompt_data
)
INSERT INTO squad.sq_cfg_agent (
    tenant_id, agent_id, is_active, agent_code, agent_name, display_alias,
    agent_type, status, readiness, description, prompt_sections, system_prompt,
    max_iters, model_id, current_release_id, revision, creator_id, creator_name, last_updater_id, last_updater_name
)
SELECT
    0,
    1000000000000000001,
    TRUE,
    'AGT-M-PLATFORM-DEFAULT',
    '平台默认小助手',
    '小助',
    'MASTER',
    'ENABLED',
    'READY',
    '全租户共享的默认日常智能助手：态度温和、专注办实事，支持日常问答办公、图片识别解读、表格与数据解析及常见问题排查。',
    sections_json,
    full_prompt,
    16,
    NULL,
    NULL,
    0,
    0,
    'system',
    0,
    'system'
FROM assembled
ON CONFLICT (agent_id) DO NOTHING;

INSERT INTO squad.sq_cfg_agent_release (
    tenant_id, release_id, master_agent_id, release_no, master_name, master_display_alias,
    model_id, dependency_digest, snapshot_json, creator_id, creator_name, last_updater_id, last_updater_name
)
SELECT
    a.tenant_id,
    1000000000000000002,
    a.agent_id,
    1,
    a.agent_name,
    a.display_alias,
    a.model_id,
    'platform-default-v1',
    jsonb_build_object(
        'master', jsonb_build_object(
            'agentId', a.agent_id,
            'agentCode', a.agent_code,
            'agentName', a.agent_name,
            'displayAlias', a.display_alias,
            'description', a.description,
            'promptSections', a.prompt_sections,
            'systemPrompt', a.system_prompt,
            'maxIters', a.max_iters,
            'modelId', a.model_id
        ),
        'subagents', '[]'::jsonb,
        'tools', '[]'::jsonb,
        'skills', '[]'::jsonb
    ),
    0,
    'system',
    0,
    'system'
FROM squad.sq_cfg_agent a
WHERE a.agent_id = 1000000000000000001
ON CONFLICT (release_id) DO NOTHING;

UPDATE squad.sq_cfg_agent
SET current_release_id = 1000000000000000002,
    is_active = TRUE
WHERE agent_id = 1000000000000000001
  AND current_release_id IS NULL;

COMMIT;
