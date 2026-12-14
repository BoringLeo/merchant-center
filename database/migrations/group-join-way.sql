-- Optional migration for operator-issued WeCom group QR. One config per tenant and group.
CREATE TABLE IF NOT EXISTS mc_group_join_way (
  target_key CHAR(64) NOT NULL PRIMARY KEY COMMENT '企业及目标群的组合摘要',
  state_key CHAR(24) NOT NULL UNIQUE COMMENT '创建进群方式时的渠道标识',
  config_id VARCHAR(128) UNIQUE COMMENT '企微进群方式配置编号',
  uploaded_image VARCHAR(1600) COMMENT '已上传的群码图片素材',
  created_at TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '群码配置创建时间'
);
