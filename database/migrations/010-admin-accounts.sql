CREATE TABLE IF NOT EXISTS mc_admin_account (
    id VARCHAR(40) PRIMARY KEY COMMENT '平台管理员主键，system-admin 为初始化超级管理员',
    username VARCHAR(128) NOT NULL UNIQUE COMMENT '登录账号，新增账号采用小写英文、数字及点、短横线、下划线',
    display_name VARCHAR(64) NOT NULL COMMENT '管理员姓名',
    phone VARCHAR(20) NULL COMMENT '联系手机号，不用于登录',
    role_code VARCHAR(20) NOT NULL COMMENT '关联 mc_admin_role.role_code，决定后台菜单及接口权限',
    enabled SMALLINT NOT NULL DEFAULT 1 COMMENT '1 启用，0 停用',
    managed SMALLINT NOT NULL DEFAULT 0 COMMENT '1 为初始化超级管理员，0 为平台创建的账号',
    password_hash VARCHAR(200) NULL COMMENT 'PBKDF2-SHA256 迭代次数、随机盐及摘要，空值须先由超管设置密码',
    version BIGINT NOT NULL DEFAULT 1 COMMENT '并发编辑及会话撤销版本号',
    last_login_at TIMESTAMP(3) NULL DEFAULT NULL COMMENT '最近一次成功登录时间',
    created_at TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间',
    updated_at TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '最近编辑时间'
);
