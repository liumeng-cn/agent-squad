-- 增量迁移：新增企业（租户）管理菜单、权限码与路由规则，并授予平台管理员角色
BEGIN;

INSERT INTO squad_user.sq_menu (menu_id, parent_menu_id, code, name, type, route_name, route_path, sort_order)
VALUES ('menu-tenants', 'menu-management', 'tenants', '企业管理', 'PAGE', 'management-tenants', '/management/tenants', 0)
ON CONFLICT (menu_id) DO NOTHING;

INSERT INTO squad_user.sq_permission (code, name, module, description, menu_id, sort_order)
VALUES ('management:tenant:query', '查询企业', 'tenants', '查看企业列表与企业选项', 'menu-tenants', 0),
       ('management:tenant:create', '新增企业', 'tenants', '新增企业租户', 'menu-tenants', 1),
       ('management:tenant:update', '修改企业', 'tenants', '修改企业名称与编码信息', 'menu-tenants', 2),
       ('management:tenant:status', '启停企业', 'tenants', '启用或停用企业租户', 'menu-tenants', 3),
       ('management:user:assign-tenant', '分配企业', 'users', '修改用户所属企业', 'menu-users', 4)
ON CONFLICT (code) DO NOTHING;

INSERT INTO squad_user.sq_role_menu (role_id, menu_id, stage)
SELECT 'role-platform-admin', 'menu-tenants', s.stage
FROM (VALUES ('DRAFT'), ('APPLIED')) AS s(stage)
ON CONFLICT (role_id, menu_id, stage) DO NOTHING;

INSERT INTO squad_user.sq_role_permission (role_id, permission_code, stage)
SELECT 'role-platform-admin', p.code, s.stage
FROM squad_user.sq_permission p
CROSS JOIN (VALUES ('DRAFT'), ('APPLIED')) AS s(stage)
WHERE p.code IN (
    'management:tenant:query',
    'management:tenant:create',
    'management:tenant:update',
    'management:tenant:status',
    'management:user:assign-tenant'
)
ON CONFLICT (role_id, permission_code, stage) DO NOTHING;

INSERT INTO squad_user.sq_permission_route (permission_code, http_method, path_pattern, sort_order)
VALUES ('management:tenant:query',       'GET',  '/tenants',                                  70),
       ('management:tenant:query',       'GET',  '/tenants/options',                          71),
       ('management:tenant:create',      'POST', '/tenants',                                  72),
       ('management:tenant:update',      'PUT',  '/tenants/[1-9][0-9]{0,18}',                 73),
       ('management:tenant:status',      'POST', '/tenants/[1-9][0-9]{0,18}/(enable|disable)',74),
       ('management:user:assign-tenant', 'PUT',  '/users/[1-9][0-9]{0,18}/tenant',            75)
ON CONFLICT (http_method, path_pattern) DO NOTHING;

UPDATE squad_user.sq_rbac_revision
SET version = version + 1,
    last_update_time = CURRENT_TIMESTAMP
WHERE code = 'authorization';

COMMIT;
