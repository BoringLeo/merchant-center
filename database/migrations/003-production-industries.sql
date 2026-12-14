-- Idempotent catalog initialization. Operational settings are entered in the admin console.
INSERT INTO mc_industry(code,name,pitch,welcome_text,staff_ids,group_id,enabled) SELECT 'FOOD','餐饮美食','','','','',0 WHERE NOT EXISTS (SELECT 1 FROM mc_industry WHERE code='FOOD');
INSERT INTO mc_industry(code,name,pitch,welcome_text,staff_ids,group_id,enabled) SELECT 'RETAIL','零售百货','','','','',0 WHERE NOT EXISTS (SELECT 1 FROM mc_industry WHERE code='RETAIL');
INSERT INTO mc_industry(code,name,pitch,welcome_text,staff_ids,group_id,enabled) SELECT 'LIFE','生活服务','','','','',0 WHERE NOT EXISTS (SELECT 1 FROM mc_industry WHERE code='LIFE');
INSERT INTO mc_industry(code,name,pitch,welcome_text,staff_ids,group_id,enabled) SELECT 'FASHION','服装服饰','','','','',0 WHERE NOT EXISTS (SELECT 1 FROM mc_industry WHERE code='FASHION');
INSERT INTO mc_industry(code,name,pitch,welcome_text,staff_ids,group_id,enabled) SELECT 'HOME','家居用品','','','','',0 WHERE NOT EXISTS (SELECT 1 FROM mc_industry WHERE code='HOME');
INSERT INTO mc_industry(code,name,pitch,welcome_text,staff_ids,group_id,enabled) SELECT 'EDU','教育培训','','','','',0 WHERE NOT EXISTS (SELECT 1 FROM mc_industry WHERE code='EDU');
