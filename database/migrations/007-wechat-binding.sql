-- 已有库升级，可重复执行。保留旧账号、原始 OpenID 和所有业绩外键。
-- 缺失 UnionID 的历史微信账号须人工核验，禁止按 OpenID 自动合并。
ALTER TABLE mc_promoter
  MODIFY COLUMN open_id VARCHAR(128) NULL COMMENT '保留历史标识，新微信账号留空';
CREATE TABLE IF NOT EXISTS mc_wechat_binding (
  app_id VARBINARY(128) NOT NULL COMMENT '公众号 AppID，按原值精确比较',
  open_id VARBINARY(512) NOT NULL COMMENT '公众号内的 OpenID，仅用于校验绑定冲突',
  promoter_id VARCHAR(64) NOT NULL COMMENT '按 UnionID 确认的地推员编号',
  PRIMARY KEY (app_id,open_id),
  INDEX ix_wechat_binding_promoter (promoter_id),
  FOREIGN KEY (promoter_id) REFERENCES mc_promoter(id)
);
