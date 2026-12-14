CREATE TABLE IF NOT EXISTS mc_baseline (
  corp_key CHAR(64) PRIMARY KEY COMMENT '企业标识摘要',
  scope_hash CHAR(64) NOT NULL COMMENT '采集范围摘要，用于防止覆盖既有范围',
  started_at TIMESTAMP(6) NOT NULL COMMENT '开始采集时间',
  frozen_at TIMESTAMP(6) NULL COMMENT '冻结时间，空值表示尚未完成'
);
CREATE TABLE IF NOT EXISTS mc_baseline_scope (
  corp_key CHAR(64) NOT NULL COMMENT '企业标识摘要',
  kind VARCHAR(8) NOT NULL COMMENT 'STAFF 为客服，GROUP 为客户群',
  scope_key CHAR(64) NOT NULL COMMENT '对应客服或客户群标识摘要',
  PRIMARY KEY(corp_key,kind,scope_key),
  FOREIGN KEY(corp_key) REFERENCES mc_baseline(corp_key)
);
CREATE TABLE IF NOT EXISTS mc_baseline_friend (
  corp_key CHAR(64) NOT NULL COMMENT '企业标识摘要',
  merchant_key CHAR(64) NOT NULL COMMENT '基线采集时已存在的客户标识摘要',
  PRIMARY KEY(corp_key,merchant_key),
  FOREIGN KEY(corp_key) REFERENCES mc_baseline(corp_key)
);
CREATE TABLE IF NOT EXISTS mc_baseline_member (
  corp_key CHAR(64) NOT NULL COMMENT '企业标识摘要',
  group_key CHAR(64) NOT NULL COMMENT '客户群标识摘要',
  merchant_key CHAR(64) NOT NULL COMMENT '基线采集时已在该群的商家标识摘要',
  PRIMARY KEY(corp_key,group_key,merchant_key),
  FOREIGN KEY(corp_key) REFERENCES mc_baseline(corp_key)
);
