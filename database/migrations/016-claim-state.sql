-- Apply once after 015. Existing business IDs remain unchanged. Two unsigned
-- decimal IDs plus two separators and an 8-character revision fit in 30 bytes.
ALTER TABLE mc_promoter
  ADD COLUMN promoter_no INT UNSIGNED NOT NULL AUTO_INCREMENT UNIQUE COMMENT '企微渠道短编号，永久关联原地推 ID';
ALTER TABLE mc_industry
  ADD COLUMN industry_no INT UNSIGNED NOT NULL AUTO_INCREMENT UNIQUE COMMENT '企微渠道短编号，永久关联原行业编码';
ALTER TABLE mc_channel
  ADD COLUMN issue_plan JSON NULL COMMENT '首次签发或核对中暂存的客服与推广配置，成功后转入快照表并清空';
