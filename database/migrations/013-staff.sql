-- Populate only from the current tenant's successful get_follow_user_list response.
-- Keep former staff for historical display. Do not grant access from old bindings.
CREATE TABLE IF NOT EXISTS mc_staff (
  staff_id VARCHAR(64) CHARACTER SET utf8mb4 COLLATE utf8mb4_bin PRIMARY KEY COMMENT '企微成员 UserID，区分大小写',
  display_name VARCHAR(128) NOT NULL COMMENT '企微姓名，不可读时保留上次姓名或使用 UserID',
  active INT NOT NULL DEFAULT 1 COMMENT '1 可接待，0 不可选，和在线状态无关',
  synced_at TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '最近一次名单同步确认时间',
  CHECK (active IN (0,1)),
  INDEX ix_staff_active_name (active,display_name)
);
