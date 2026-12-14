-- Run after the catalog seed. Old channels and their welcome snapshots are immutable.
CREATE TABLE IF NOT EXISTS mc_promotion (
  id BIGINT AUTO_INCREMENT PRIMARY KEY COMMENT '推广配置编号，后台以 QR-IND- 序号展示',
  industry_code VARCHAR(32) NOT NULL COMMENT '所属行业，创建后固定',
  pitch VARCHAR(1000) NOT NULL COMMENT '本配置的 H5 推广话术',
  version INT NOT NULL DEFAULT 1 COMMENT '配置编辑与默认切换版本',
  default_for VARCHAR(32) NULL UNIQUE COMMENT '默认配置填所属行业编码，同一行业最多一条，其他配置留空',
  deleted_at TIMESTAMP(3) NULL COMMENT '删除时间，历史渠道保留',
  legacy_version INT NULL COMMENT '旧行业配置迁入时的版本上界，仅旧配置有值',
  CHECK (default_for IS NULL OR (default_for=industry_code AND deleted_at IS NULL)),
  INDEX ix_promotion_industry (industry_code,deleted_at),
  FOREIGN KEY (industry_code) REFERENCES mc_industry(code)
);

CREATE TABLE IF NOT EXISTS mc_promotion_staff (
  promotion_id BIGINT NOT NULL COMMENT '推广配置编号',
  staff_id VARBINARY(256) NOT NULL COMMENT '企微成员 UserID，精确区分大小写',
  sort_order INT NOT NULL COMMENT '客服轮换顺序，从 1 开始',
  PRIMARY KEY (promotion_id,staff_id),
  UNIQUE (promotion_id,sort_order),
  FOREIGN KEY (promotion_id) REFERENCES mc_promotion(id)
);

CREATE TABLE IF NOT EXISTS mc_channel_promotion (
  channel_key VARCHAR(64) PRIMARY KEY COMMENT '已签发的地推渠道',
  promotion_id BIGINT NOT NULL COMMENT '签发时所属推广配置，切换默认后保持不变',
  INDEX ix_channel_promotion (promotion_id),
  FOREIGN KEY (channel_key) REFERENCES mc_channel(channel_key) ON DELETE CASCADE,
  FOREIGN KEY (promotion_id) REFERENCES mc_promotion(id)
);

-- Skip all previously migrated industries, including deleted configurations.
INSERT INTO mc_promotion (industry_code,pitch,default_for,legacy_version)
SELECT i.code,i.pitch,i.code,i.version FROM mc_industry i
LEFT JOIN mc_promotion p ON p.industry_code=i.code
LEFT JOIN mc_industry_deleted d ON d.industry_code=i.code
WHERE p.id IS NULL AND d.industry_code IS NULL AND TRIM(i.pitch)<>'' AND TRIM(i.staff_ids)<>''
ORDER BY i.code;

-- 1000 characters hold at most 500 comma-separated IDs. Preserve the original order.
INSERT INTO mc_promotion_staff (promotion_id,staff_id,sort_order)
WITH RECURSIVE positions(pos) AS (
  SELECT 1 UNION ALL SELECT pos+1 FROM positions WHERE pos<500
)
SELECT p.id,TRIM(REGEXP_SUBSTR(i.staff_ids,'[^,]+',1,n.pos)),n.pos
FROM mc_promotion p JOIN mc_industry i ON i.code=p.default_for
JOIN positions n ON n.pos <= 1+CHAR_LENGTH(i.staff_ids)-CHAR_LENGTH(REPLACE(i.staff_ids,',',''))
LEFT JOIN mc_promotion_staff s ON s.promotion_id=p.id
WHERE s.promotion_id IS NULL AND p.legacy_version IS NOT NULL AND p.version=1 AND p.deleted_at IS NULL;

-- Prior to the split each industry had one configuration, across all its revisions.
-- Never move an attributed channel or backfill a later version after a default switch.
INSERT INTO mc_channel_promotion (channel_key,promotion_id)
SELECT c.channel_key,p.id FROM mc_channel c
JOIN mc_promotion p ON p.industry_code=c.industry_code AND c.config_version<=p.legacy_version
LEFT JOIN mc_channel_promotion cp ON cp.channel_key=c.channel_key
WHERE cp.channel_key IS NULL;
