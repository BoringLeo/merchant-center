-- New contact ways keep an immutable welcome plan for each eligible recipient.
-- Historical single-user channels still use mc_channel.staff_id and its snapshots.
CREATE TABLE IF NOT EXISTS mc_channel_staff (
  channel_key VARCHAR(64) NOT NULL COMMENT '签发渠道，关联企微 State',
  staff_id VARCHAR(64) NOT NULL COMMENT '签发时可接待的企微成员 UserID',
  welcome_snapshot VARCHAR(1000) NOT NULL COMMENT '该成员在本行业的欢迎语，空串表示不发',
  welcome_image_snapshot VARCHAR(1600) NOT NULL COMMENT '签发时的群码素材，空串按群配置处理',
  PRIMARY KEY (channel_key, staff_id),
  INDEX ix_channel_staff_user (staff_id),
  FOREIGN KEY (channel_key) REFERENCES mc_channel(channel_key) ON DELETE CASCADE
);
