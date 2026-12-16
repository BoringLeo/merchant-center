CREATE TABLE IF NOT EXISTS mc_promoter (
  id VARCHAR(64) PRIMARY KEY COMMENT '地推人员内部编号',
  open_id VARCHAR(128) NULL UNIQUE COMMENT '保留历史标识，新微信账号留空',
  union_id VARCHAR(128) UNIQUE COMMENT '微信登录唯一身份，存量未绑定账号可空',
  display_name VARCHAR(128) NOT NULL COMMENT '地推人员显示名称', enabled INT NOT NULL DEFAULT 1 COMMENT '1 启用，0 停用'
);
CREATE TABLE IF NOT EXISTS mc_wechat_binding (
  app_id VARBINARY(128) NOT NULL COMMENT '公众号 AppID，按原值精确比较',
  open_id VARBINARY(512) NOT NULL COMMENT '公众号内的 OpenID，仅用于校验绑定冲突',
  promoter_id VARCHAR(64) NOT NULL COMMENT '按 UnionID 确认的地推员编号',
  PRIMARY KEY (app_id,open_id),
  INDEX ix_wechat_binding_promoter (promoter_id),
  FOREIGN KEY (promoter_id) REFERENCES mc_promoter(id)
);
CREATE TABLE IF NOT EXISTS mc_industry (
  code VARCHAR(32) PRIMARY KEY COMMENT '行业编码', name VARCHAR(64) NOT NULL COMMENT '行业名称', pitch VARCHAR(1000) NOT NULL COMMENT '当前默认推广话术',
  welcome_text VARCHAR(1000) NOT NULL COMMENT '行业默认欢迎语', welcome_image VARCHAR(1600) NOT NULL DEFAULT '' COMMENT '欢迎消息图片素材', staff_ids VARCHAR(1000) NOT NULL COMMENT '默认推广方案的接待成员 UserID，逗号分隔', group_id VARCHAR(128) NOT NULL COMMENT '目标客户群 ChatId，空串表示仅加好友',
  enabled INT NOT NULL DEFAULT 1 COMMENT '1 启用，0 停用，软删除另查 mc_industry_deleted', version INT NOT NULL DEFAULT 1 COMMENT '配置版本，变更后用于识别旧渠道', claim_seq BIGINT NOT NULL DEFAULT 0 COMMENT '历史领码序号'
);
CREATE TABLE IF NOT EXISTS mc_channel (
  channel_key VARCHAR(64) PRIMARY KEY COMMENT '渠道编号，对应企微联系我配置的 state', promoter_id VARCHAR(64) NOT NULL COMMENT '业绩归属地推人员编号', industry_code VARCHAR(32) NOT NULL COMMENT '行业编码',
  welcome_snapshot VARCHAR(1000) COMMENT '签发时的欢迎语快照', welcome_image_snapshot VARCHAR(1600) COMMENT '签发时的欢迎图片快照', staff_id VARCHAR(64) NOT NULL COMMENT '单人码的企微成员，多人码留空并关联 mc_channel_staff', group_id VARCHAR(128) NOT NULL COMMENT '签发时的目标客户群 ChatId', config_version INT NOT NULL COMMENT '签发时的行业配置版本',
  request_key VARCHAR(96) NOT NULL COMMENT '首次领码请求标识', qr_url VARCHAR(1600) COMMENT '历史二维码地址，新渠道从企微获取地址后直接返回', remote_config_id VARCHAR(128) COMMENT '企微联系我配置的 config_id',
  provision_status VARCHAR(16) NOT NULL DEFAULT 'READY' COMMENT '渠道签发状态，READY 表示可用', created_at TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '渠道创建时间',
  UNIQUE (promoter_id,request_key), INDEX ix_channel_lookup (promoter_id,industry_code,config_version,staff_id),
  FOREIGN KEY (promoter_id) REFERENCES mc_promoter(id), FOREIGN KEY (industry_code) REFERENCES mc_industry(code)
);
CREATE TABLE IF NOT EXISTS mc_claim (
  promoter_id VARCHAR(64) NOT NULL COMMENT '领码地推人员编号', request_key VARCHAR(96) NOT NULL COMMENT '领码幂等标识，与地推人员编号共同唯一', channel_key VARCHAR(64) NOT NULL COMMENT '实际使用的渠道编号',
  created_at TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '领码记录创建时间', PRIMARY KEY (promoter_id,request_key),
  FOREIGN KEY (channel_key) REFERENCES mc_channel(channel_key)
);
CREATE TABLE IF NOT EXISTS mc_friend (
  merchant_key VARCHAR(128) PRIMARY KEY COMMENT '企业范围内的商家标识摘要，按商家唯一计数', channel_key VARCHAR(64) NOT NULL COMMENT '首次有效加友归属渠道，关联 mc_channel', added_at TIMESTAMP(3) NOT NULL COMMENT '有效加友时间',
  INDEX ix_friend_channel_time (channel_key,added_at), FOREIGN KEY (channel_key) REFERENCES mc_channel(channel_key)
);
CREATE TABLE IF NOT EXISTS mc_joined (
  merchant_key VARCHAR(128) PRIMARY KEY COMMENT '已加友商家标识，沿 mc_friend 和 mc_channel 查询地推人员', group_id VARCHAR(128) NOT NULL COMMENT '核实入群的目标客户群 ChatId', joined_at TIMESTAMP(3) NOT NULL COMMENT '核实的入群时间',
  INDEX ix_joined_group_time (group_id,joined_at), FOREIGN KEY (merchant_key) REFERENCES mc_friend(merchant_key)
);
CREATE TABLE IF NOT EXISTS mc_log (
  id BIGINT AUTO_INCREMENT PRIMARY KEY COMMENT '日志流水号', service_name VARCHAR(40) NOT NULL COMMENT '服务名称', event_name VARCHAR(64) NOT NULL COMMENT '业务事件名称',
  level VARCHAR(12) NOT NULL COMMENT '日志级别', trace_id VARCHAR(64) NOT NULL COMMENT '请求追踪编号', entity_key VARCHAR(128) COMMENT '关联业务对象标识', detail VARCHAR(512) COMMENT '事件摘要',
  created_at TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '记录时间', INDEX ix_log_service_time(service_name,created_at),
  INDEX ix_log_trace(trace_id), INDEX ix_log_event_time(event_name,created_at), INDEX ix_log_level_time(level,created_at)
);
