-- =============================================================
-- 迁移 V18：DEMO 演示中心同步评估者量表按需创建规则
-- V17 只清理了华山 / 瑞金两家新医院预置的评估者施测量表，
-- DEMO 演示中心仍保留早期预置 / 测试产生的未完成评估者量表，
-- 导致三个医院规则不一致（评估者区默认应有空态，仅显示已选择创建的量表）。
-- 本迁移清理 DEMO 中心下所有未完成的评估者施测量表（含其已保存条目），
-- 保留已完成（status = 2）的评估记录，作为历史结果展示。
-- =============================================================

DELETE FROM item_response ir
USING assessment a, subject sub
WHERE ir.assessment_id = a.id
  AND a.subject_id = sub.id
  AND sub.site_id = '00000000-0000-0000-0000-000000000001'
  AND a.filled_by_role = 3
  AND a.status IN (0, 1)
  AND a.invite_code_id IS NULL;

DELETE FROM assessment a
USING subject sub
WHERE a.subject_id = sub.id
  AND sub.site_id = '00000000-0000-0000-0000-000000000001'
  AND a.filled_by_role = 3
  AND a.status IN (0, 1)
  AND a.invite_code_id IS NULL;
