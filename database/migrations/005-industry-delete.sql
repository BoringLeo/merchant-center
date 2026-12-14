-- Keep the industry row and its code for historical channels and claims.
-- Apply after 001-core.sql. Existing installations need no data backfill.
CREATE TABLE IF NOT EXISTS mc_industry_deleted (
  industry_code VARCHAR(32) PRIMARY KEY COMMENT '已软删除的行业编码，保留历史渠道关联',
  deleted_at TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '软删除时间',
  FOREIGN KEY (industry_code) REFERENCES mc_industry(code)
);
