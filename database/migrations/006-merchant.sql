-- Optional merchant names. Existing attribution and callback rows remain untouched.
CREATE TABLE IF NOT EXISTS mc_merchant_profile (
  merchant_key VARCHAR(128) PRIMARY KEY COMMENT '商家标识摘要，对应 mc_friend',
  display_name VARCHAR(128) NOT NULL COMMENT '商家显示名称'
);
