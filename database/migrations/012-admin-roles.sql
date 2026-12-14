CREATE TABLE IF NOT EXISTS mc_admin_role (
    role_code VARCHAR(20) PRIMARY KEY COMMENT '对应账号表中的 role_code',
    role_name VARCHAR(40) NOT NULL COMMENT '管理后台角色名称',
    enabled SMALLINT NOT NULL DEFAULT 1 COMMENT '0 禁止该角色访问后台',
    initialized SMALLINT NOT NULL DEFAULT 0 COMMENT '默认权限仅首次写入，重启不得恢复已撤销权限',
    CHECK (enabled IN (0,1)),
    CHECK (initialized IN (0,1))
);
CREATE TABLE IF NOT EXISTS mc_admin_role_menu (
    role_code VARCHAR(20) NOT NULL COMMENT '管理员角色编码',
    menu_code VARCHAR(32) NOT NULL COMMENT '前端菜单和后台接口共同使用的权限标识',
    display_order SMALLINT NOT NULL COMMENT '菜单展示顺序',
    PRIMARY KEY (role_code, menu_code),
    FOREIGN KEY (role_code) REFERENCES mc_admin_role(role_code)
);
INSERT INTO mc_admin_role(role_code, role_name)
SELECT seed.code, seed.label FROM (
    SELECT 'SUPER_ADMIN' AS code, '超级管理员' AS label
    UNION ALL SELECT 'OPERATOR', '运营管理员'
) seed LEFT JOIN mc_admin_role r ON r.role_code=seed.code
WHERE r.role_code IS NULL;

INSERT INTO mc_admin_role_menu(role_code, menu_code, display_order)
SELECT r.role_code, m.code, m.seq FROM mc_admin_role r
CROSS JOIN (
    SELECT 'promoters' AS code, 1 AS seq UNION ALL SELECT 'industries', 2
    UNION ALL SELECT 'promotions', 3 UNION ALL SELECT 'welcome', 4
    UNION ALL SELECT 'accounts', 5 UNION ALL SELECT 'overview', 6
    UNION ALL SELECT 'conversions', 7 UNION ALL SELECT 'monitor', 8
    UNION ALL SELECT 'events', 9
) m
LEFT JOIN mc_admin_role_menu existing ON existing.role_code=r.role_code AND existing.menu_code=m.code
WHERE existing.role_code IS NULL AND r.initialized=0 AND (r.role_code='SUPER_ADMIN' OR (r.role_code='OPERATOR' AND m.seq IN (1,2,3,4,6,7)));
UPDATE mc_admin_role SET initialized=1 WHERE initialized=0 AND role_code IN ('SUPER_ADMIN','OPERATOR');
