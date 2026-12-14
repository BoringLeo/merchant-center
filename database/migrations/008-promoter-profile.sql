ALTER TABLE mc_promoter ADD COLUMN phone VARCHAR(20) NULL COMMENT '地推人员联系手机号，未补录时为空，不作为登录标识';
ALTER TABLE mc_promoter ADD COLUMN last_login_at TIMESTAMP(3) NULL DEFAULT NULL COMMENT '地推人员最近一次成功登录 H5 的时间';
