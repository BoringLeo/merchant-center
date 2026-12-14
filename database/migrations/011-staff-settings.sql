-- Apply after 004. Industry-specific overrides retain precedence over staff defaults.
CREATE TABLE IF NOT EXISTS mc_welcome_staff (
  staff_id VARBINARY(256) PRIMARY KEY COMMENT '企微客户联系成员 UserID，区分大小写',
  enabled INT NOT NULL COMMENT '添加好友后自动发送，1 开启，0 关闭（含群码）',
  parts_json TEXT NOT NULL COMMENT '按发送顺序排列的欢迎文字，使用换行符拼接',
  version BIGINT AUTO_INCREMENT UNIQUE COMMENT '客服话术修订号，每次重设均重新签发',
  CHECK (enabled IN (0,1))
);
