-- 企业配置管理接口权限路由：路径为管理前缀之后的部分，按排序号依次匹配。
INSERT INTO squad_user.sq_permission_route (permission_code, http_method, path_pattern, sort_order)
VALUES ('management:tenant:query', 'GET', '/tenant-config', 76),
       ('management:tenant:update', 'PUT', '/tenant-config', 77)
ON CONFLICT
    (http_method, path_pattern)
    DO NOTHING;
