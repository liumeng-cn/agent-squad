-- Agent 配置目录菜单名统一为英文：Model / MCP / Tool / Agent。
-- 只更新展示名称，不改 menu_id、code、路由与授权关系；可重复执行。
UPDATE squad_user.sq_menu
SET name = CASE menu_id
               WHEN 'menu-agent-model' THEN 'Model'
               WHEN 'menu-agent-tool' THEN 'Tool'
               ELSE name
    END
WHERE menu_id IN ('menu-agent-model', 'menu-agent-tool');
