-- Apply after 001-core. No historical channel snapshots are changed.
CREATE TABLE IF NOT EXISTS mc_welcome_template (
  template_name VARCHAR(64) PRIMARY KEY COMMENT '欢迎话术模板名',
  parts_json TEXT NOT NULL COMMENT '按顺序排列的消息内容 JSON'
);

CREATE TABLE IF NOT EXISTS mc_welcome_override (
  industry_code VARCHAR(32) NOT NULL COMMENT '行业编码',
  -- WeCom identifiers are opaque. VARBINARY preserves case under MySQL's default collation.
  staff_id VARBINARY(256) NOT NULL COMMENT '企微接待成员 UserID',
  enabled INT NOT NULL COMMENT '该行业和客服组合的发送开关',
  parts_json TEXT NOT NULL COMMENT '覆盖通用设置的消息内容 JSON',
  PRIMARY KEY (industry_code, staff_id),
  FOREIGN KEY (industry_code) REFERENCES mc_industry(code),
  CHECK (enabled IN (0,1))
);
