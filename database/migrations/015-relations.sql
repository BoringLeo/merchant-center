-- 获客及入群是历史事实，当前关系独立更新。迁移旧数据时不推断已发生但未记录的删除。
CREATE TABLE IF NOT EXISTS mc_friend_staff (
  merchant_key VARCHAR(128) PRIMARY KEY COMMENT '首次有效获客的商家摘要',
  staff_id VARCHAR(64) NOT NULL COMMENT '首次正式加友事件中的接待成员 UserID',
  FOREIGN KEY (merchant_key) REFERENCES mc_friend(merchant_key)
);

CREATE TABLE IF NOT EXISTS mc_contact_relation (
  merchant_key VARCHAR(128) NOT NULL COMMENT '商家摘要，允许删除回调先于正式添加到达',
  staff_id VARCHAR(64) NOT NULL COMMENT '发生变更的接待成员 UserID',
  relation_status VARCHAR(24) NOT NULL COMMENT 'UNKNOWN 存量待核实，ACTIVE 有效，STAFF_DELETED 客服删除，CUSTOMER_DELETED 客户删除',
  changed_at TIMESTAMP(3) NOT NULL COMMENT '最近一次关系变更的企微事件时间',
  PRIMARY KEY (merchant_key, staff_id),
  CHECK (relation_status IN ('UNKNOWN','ACTIVE','STAFF_DELETED','CUSTOMER_DELETED'))
);

CREATE TABLE IF NOT EXISTS mc_group_state (
  group_id VARCHAR(128) PRIMARY KEY COMMENT '目标客户群 ChatId',
  checked_at TIMESTAMP(3) NULL COMMENT '最近成功核对的成员快照请求时间',
  dismissed_at TIMESTAMP(3) NULL COMMENT '群解散事件时间，解散后不再核对成员'
);

CREATE TABLE IF NOT EXISTS mc_group_relation (
  merchant_key VARCHAR(128) NOT NULL COMMENT '历史入群的商家摘要',
  group_id VARCHAR(128) NOT NULL COMMENT '目标客户群 ChatId',
  relation_status VARCHAR(16) NOT NULL COMMENT 'UNKNOWN 存量待核实，JOINED 在群，LEFT 已退群或被移出，DISMISSED 群已解散',
  changed_at TIMESTAMP(3) NOT NULL COMMENT '入群时间、核对到离群的时间或群解散时间',
  PRIMARY KEY (merchant_key, group_id),
  INDEX ix_group_relation (group_id, relation_status),
  FOREIGN KEY (merchant_key) REFERENCES mc_joined(merchant_key),
  CHECK (relation_status IN ('UNKNOWN','JOINED','LEFT','DISMISSED'))
);

-- 存量单人码按旧渠道还原接待人。重复执行不覆盖已处理的关系变更。
INSERT INTO mc_contact_relation (merchant_key, staff_id, relation_status, changed_at)
SELECT f.merchant_key, COALESCE(s.staff_id,c.staff_id), 'UNKNOWN', f.added_at
FROM mc_friend f JOIN mc_channel c ON c.channel_key=f.channel_key
LEFT JOIN mc_friend_staff s ON s.merchant_key=f.merchant_key
LEFT JOIN mc_contact_relation r ON r.merchant_key=f.merchant_key AND r.staff_id=COALESCE(s.staff_id,c.staff_id)
WHERE r.merchant_key IS NULL AND COALESCE(s.staff_id,c.staff_id) <> '';

INSERT INTO mc_group_relation (merchant_key, group_id, relation_status, changed_at)
SELECT j.merchant_key, j.group_id, 'UNKNOWN', j.joined_at
FROM mc_joined j LEFT JOIN mc_group_relation r ON r.merchant_key=j.merchant_key AND r.group_id=j.group_id
WHERE r.merchant_key IS NULL;
