-- MySQL 8.4. Select the target schema before running these read-only checks.
SELECT DATABASE() AS schema_name, @@version AS server_version,
       @@collation_database AS schema_collation;

WITH expected AS (
    SELECT 'mc_admin_account' AS name
    UNION ALL SELECT 'mc_admin_role' AS name
    UNION ALL SELECT 'mc_admin_role_menu' AS name
    UNION ALL SELECT 'mc_baseline' AS name
    UNION ALL SELECT 'mc_baseline_friend' AS name
    UNION ALL SELECT 'mc_baseline_member' AS name
    UNION ALL SELECT 'mc_baseline_scope' AS name
    UNION ALL SELECT 'mc_cb_event' AS name
    UNION ALL SELECT 'mc_cb_welcome' AS name
    UNION ALL SELECT 'mc_channel' AS name
    UNION ALL SELECT 'mc_channel_promotion' AS name
    UNION ALL SELECT 'mc_claim' AS name
    UNION ALL SELECT 'mc_friend' AS name
    UNION ALL SELECT 'mc_group_join_way' AS name
    UNION ALL SELECT 'mc_industry' AS name
    UNION ALL SELECT 'mc_industry_deleted' AS name
    UNION ALL SELECT 'mc_joined' AS name
    UNION ALL SELECT 'mc_log' AS name
    UNION ALL SELECT 'mc_merchant_profile' AS name
    UNION ALL SELECT 'mc_promoter' AS name
    UNION ALL SELECT 'mc_promotion' AS name
    UNION ALL SELECT 'mc_promotion_staff' AS name
    UNION ALL SELECT 'mc_wechat_binding' AS name
    UNION ALL SELECT 'mc_welcome_override' AS name
    UNION ALL SELECT 'mc_welcome_staff' AS name
    UNION ALL SELECT 'mc_welcome_template' AS name
    UNION ALL SELECT 'mc_staff' AS name
    UNION ALL SELECT 'mc_channel_staff' AS name
    UNION ALL SELECT 'mc_friend_staff' AS name
    UNION ALL SELECT 'mc_contact_relation' AS name
    UNION ALL SELECT 'mc_group_relation' AS name
    UNION ALL SELECT 'mc_group_state' AS name
    UNION ALL SELECT 'mc_relation_history' AS name
)
SELECT COUNT(t.table_name) AS tables_present, COUNT(*) AS tables_required,
       GROUP_CONCAT(IF(t.table_name IS NULL, e.name, NULL)) AS missing_tables
FROM expected e LEFT JOIN information_schema.tables t
  ON t.table_schema=DATABASE() AND t.table_name=e.name AND t.table_type='BASE TABLE';

SELECT r.role_code, r.enabled, COUNT(m.menu_code) AS menu_count
FROM mc_admin_role r LEFT JOIN mc_admin_role_menu m ON r.role_code=m.role_code
GROUP BY r.role_code, r.enabled ORDER BY r.role_code DESC;

SELECT COUNT(*) AS industry_count, SUM(enabled) AS enabled_industries FROM mc_industry;
SELECT COUNT(*) AS admins FROM mc_admin_account;
SELECT COUNT(*) AS promoters FROM mc_promoter;
SELECT COUNT(*) AS channels FROM mc_channel;

SELECT COUNT(*) AS views_present, 2 AS views_required
FROM information_schema.views WHERE table_schema=DATABASE()
  AND table_name IN ('mc_active_friend','mc_active_joined');
SELECT COUNT(*) AS claim_columns_present, 3 AS claim_columns_required
FROM information_schema.columns WHERE table_schema=DATABASE()
  AND (table_name,column_name) IN (('mc_promoter','promoter_no'),('mc_industry','industry_no'),('mc_channel','issue_plan'));
