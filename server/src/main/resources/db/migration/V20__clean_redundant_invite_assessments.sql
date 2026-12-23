-- =============================================================
-- 迁移 V20：清理历史上冗余的量表记录
-- 规则：同一受试者、同一访视、同一量表只保留一份；通过邀请码填写的量表也只能有一份。
-- 1) V16 预置的受试者 / 知情者草稿没有绑定任何邀请码（invite_code_id IS NULL），
--    属于错误冗余，连同其条目作答一起删除；
-- 2) 按需勾选或测试产生但从未作答的空草稿（status = 0、0 项作答），删除；
-- 3) 绑定在已作废邀请码上的空草稿，删除。
-- =============================================================

DELETE FROM item_response ir
USING assessment a
WHERE ir.assessment_id = a.id
  AND a.filled_by_role IN (1, 2)
  AND a.status = 0
  AND a.invite_code_id IS NULL;

DELETE FROM operation_event oe
USING assessment a
WHERE oe.assessment_id = a.id
  AND a.filled_by_role IN (1, 2)
  AND a.status = 0
  AND a.invite_code_id IS NULL;

DELETE FROM assessment a
WHERE a.filled_by_role IN (1, 2)
  AND a.status = 0
  AND a.invite_code_id IS NULL;

DELETE FROM item_response ir
USING assessment a
WHERE ir.assessment_id = a.id
  AND a.status = 0
  AND COALESCE(a.item_done_count, 0) = 0
  AND a.invite_code_id IS NULL;

DELETE FROM operation_event oe
USING assessment a
WHERE oe.assessment_id = a.id
  AND a.status = 0
  AND COALESCE(a.item_done_count, 0) = 0
  AND a.invite_code_id IS NULL;

DELETE FROM assessment a
WHERE a.status = 0
  AND COALESCE(a.item_done_count, 0) = 0
  AND a.invite_code_id IS NULL;

DELETE FROM assessment a
USING invite_code ic
WHERE a.invite_code_id = ic.id
  AND ic.status = 4
  AND a.status = 0
  AND COALESCE(a.item_done_count, 0) = 0;
