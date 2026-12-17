-- 先执行 015。迁移时暂停回调写入，仅回填旧表可证实的首次事件及最后一次变更。
-- 保留 mc_friend / mc_joined 首次事实，当前关系和事件历史分别维护。
ALTER TABLE mc_contact_relation
  ADD COLUMN channel_key VARCHAR(64) NULL COMMENT '本轮好友关系的展示来源，未带渠道重加沿用该客服上次明确来源',
  ADD COLUMN added_at TIMESTAMP(3) NULL COMMENT '本轮好友关系建立时间',
  ADD INDEX ix_contact_active (relation_status,merchant_key,added_at);

ALTER TABLE mc_group_relation
  ADD COLUMN channel_key VARCHAR(64) NULL COMMENT '最近一次可核实入群对应的来源渠道',
  ADD COLUMN staff_id VARCHAR(64) NULL COMMENT '对应接待成员',
  ADD COLUMN joined_at TIMESTAMP(3) NULL COMMENT '最近一次可核实的进群时间',
  ADD INDEX ix_member_active (relation_status,merchant_key,joined_at);

CREATE TABLE IF NOT EXISTS mc_relation_history (
  event_key CHAR(64) PRIMARY KEY COMMENT '同一商家同一关系动作的幂等标识',
  merchant_key VARCHAR(128) NOT NULL COMMENT '企业范围内的商家摘要',
  action_type VARCHAR(24) NOT NULL COMMENT 'ADD 加友或重加，STAFF_DELETED 客服删除，CUSTOMER_DELETED 客户删除，JOIN 入群或重入，LEFT 退群或移出，DISMISSED 群解散',
  occurred_at TIMESTAMP(3) NOT NULL COMMENT '企微事件或入群时间，无法取得离群时间时记首次核实离群的快照时间',
  recorded_at TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '本地实际入库时间',
  channel_key VARCHAR(64) NULL COMMENT '明确来源，未携带 State 的加友事件留空',
  promoter_id VARCHAR(64) NULL COMMENT '来源地推编号快照',
  industry_code VARCHAR(32) NULL COMMENT '来源行业编码快照',
  staff_id VARCHAR(64) NULL COMMENT '接待成员 UserID',
  group_id VARCHAR(128) NULL COMMENT '群动作的目标客户群 ChatId',
  source_type VARCHAR(16) NOT NULL COMMENT 'CALLBACK 企微回调，SNAPSHOT 群成员核对，MIGRATION 存量迁移',
  CHECK (action_type IN ('ADD','STAFF_DELETED','CUSTOMER_DELETED','JOIN','LEFT','DISMISSED')),
  CHECK (source_type IN ('CALLBACK','SNAPSHOT','MIGRATION')),
  INDEX ix_history_contact (merchant_key,staff_id,occurred_at),
  INDEX ix_history_group (group_id,merchant_key,occurred_at),
  INDEX ix_history_promoter (promoter_id,industry_code,occurred_at),
  INDEX ix_history_channel (channel_key,action_type,merchant_key),
  INDEX ix_history_time (occurred_at,action_type)
);

UPDATE mc_contact_relation r JOIN mc_friend f ON f.merchant_key=r.merchant_key
JOIN mc_channel c ON c.channel_key=f.channel_key
LEFT JOIN mc_friend_staff s ON s.merchant_key=f.merchant_key
SET r.channel_key=f.channel_key, r.added_at=IF(r.relation_status='ACTIVE',r.changed_at,f.added_at)
WHERE r.staff_id=COALESCE(s.staff_id,c.staff_id);

UPDATE mc_group_relation r JOIN mc_joined j ON j.merchant_key=r.merchant_key AND j.group_id=r.group_id
JOIN mc_friend f ON f.merchant_key=j.merchant_key
JOIN mc_channel c ON c.channel_key=f.channel_key AND c.group_id=r.group_id
LEFT JOIN mc_friend_staff s ON s.merchant_key=f.merchant_key
SET r.channel_key=f.channel_key, r.staff_id=COALESCE(s.staff_id,NULLIF(c.staff_id,'')), r.joined_at=j.joined_at
WHERE j.joined_at >= f.added_at;

INSERT INTO mc_relation_history(event_key,merchant_key,action_type,occurred_at,channel_key,promoter_id,industry_code,staff_id,group_id,source_type)
SELECT SHA2(CONCAT('legacy-add:',f.merchant_key),256),f.merchant_key,'ADD',f.added_at,
       c.channel_key,c.promoter_id,c.industry_code,COALESCE(s.staff_id,NULLIF(c.staff_id,'')),NULL,'MIGRATION'
FROM mc_friend f JOIN mc_channel c ON c.channel_key=f.channel_key
LEFT JOIN mc_friend_staff s ON s.merchant_key=f.merchant_key
UNION ALL
SELECT SHA2(CONCAT('legacy-join:',j.merchant_key),256),j.merchant_key,'JOIN',j.joined_at,
       c.channel_key,c.promoter_id,c.industry_code,r.staff_id,j.group_id,'MIGRATION'
FROM mc_joined j LEFT JOIN mc_group_relation r ON r.merchant_key=j.merchant_key AND r.group_id=j.group_id
LEFT JOIN mc_channel c ON c.channel_key=r.channel_key
UNION ALL
SELECT SHA2(CONCAT('legacy-contact:',r.merchant_key,':',r.staff_id),256),r.merchant_key,
       IF(r.relation_status='ACTIVE','ADD',r.relation_status),r.changed_at,
       c.channel_key,c.promoter_id,c.industry_code,r.staff_id,NULL,'MIGRATION'
FROM mc_contact_relation r LEFT JOIN mc_friend f ON f.merchant_key=r.merchant_key
LEFT JOIN mc_channel c ON c.channel_key=r.channel_key AND r.relation_status <> 'ACTIVE'
WHERE r.relation_status IN ('STAFF_DELETED','CUSTOMER_DELETED')
   OR (r.relation_status='ACTIVE' AND (r.channel_key IS NULL OR r.changed_at>f.added_at))
UNION ALL
SELECT SHA2(CONCAT('legacy-group:',r.merchant_key,':',r.group_id),256),r.merchant_key,r.relation_status,r.changed_at,
       c.channel_key,c.promoter_id,c.industry_code,r.staff_id,r.group_id,'MIGRATION'
FROM mc_group_relation r LEFT JOIN mc_channel c ON c.channel_key=r.channel_key
WHERE r.relation_status IN ('LEFT','DISMISSED');

-- 当前展示每个商家各计一次，不改变历史，不预设后续结算规则。
CREATE OR REPLACE SQL SECURITY INVOKER VIEW mc_active_friend AS
SELECT merchant_key, channel_key, staff_id, added_at
FROM (
  SELECT r.merchant_key, r.channel_key, r.staff_id, r.added_at,
         ROW_NUMBER() OVER (PARTITION BY r.merchant_key ORDER BY r.added_at,
                            IF(r.staff_id=fs.staff_id,0,1),r.staff_id,r.channel_key) AS seq
    FROM mc_contact_relation r LEFT JOIN mc_friend_staff fs ON fs.merchant_key=r.merchant_key
   WHERE r.relation_status='ACTIVE' AND r.channel_key IS NOT NULL AND r.added_at IS NOT NULL
) active_contacts WHERE seq=1;

CREATE OR REPLACE SQL SECURITY INVOKER VIEW mc_active_joined AS
SELECT merchant_key, channel_key, staff_id, group_id, joined_at
FROM (
  SELECT r.merchant_key, r.channel_key, r.staff_id, r.group_id, r.joined_at,
         ROW_NUMBER() OVER (PARTITION BY r.merchant_key ORDER BY r.joined_at DESC,r.group_id,r.channel_key) AS seq
    FROM mc_group_relation r LEFT JOIN mc_group_state g ON g.group_id=r.group_id
   WHERE r.relation_status='JOINED' AND g.dismissed_at IS NULL
     AND r.channel_key IS NOT NULL AND r.joined_at IS NOT NULL AND r.staff_id IS NOT NULL
) active_members WHERE seq=1;
