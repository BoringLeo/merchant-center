CREATE TABLE IF NOT EXISTS mc_cb_event (
  event_key CHAR(64) PRIMARY KEY COMMENT '回调或对账任务的去重键',
  kind VARCHAR(24) NOT NULL COMMENT 'contact 客户变更，group 客户群变更，snapshot 定时核对群成员',
  payload MEDIUMTEXT COMMENT '企微回调密文，正常处理后清空，定时核对无密文',
  trace_key VARCHAR(128) COMMENT '请求追踪编号',
  msg_sig VARCHAR(64) COMMENT '企微消息签名',
  sent_at VARCHAR(32) COMMENT '企微签名时间戳',
  nonce VARCHAR(256) COMMENT '企微签名随机串',
  group_key VARCHAR(128) COMMENT '定时核对的客户群 ChatId',
  status VARCHAR(16) NOT NULL COMMENT '任务处理状态',
  attempts INT NOT NULL DEFAULT 0 COMMENT '已尝试处理的次数',
  next_at TIMESTAMP NOT NULL COMMENT '下次可执行时间',
  lease_until TIMESTAMP NULL COMMENT '处理任务占用截止时间',
  created_at TIMESTAMP NOT NULL COMMENT '接收事件或生成任务的时间',
  INDEX ix_cb_queue(status, next_at)
);
CREATE TABLE IF NOT EXISTS mc_cb_welcome (
  welcome_key CHAR(64) PRIMARY KEY COMMENT '欢迎消息发送去重键',
  event_key CHAR(64) NOT NULL COMMENT '触发发送的回调事件键',
  status VARCHAR(32) NOT NULL COMMENT '发送状态，UNCERTAIN 需人工核对',
  recorded_at TIMESTAMP NOT NULL COMMENT '发送状态记录时间'
);
