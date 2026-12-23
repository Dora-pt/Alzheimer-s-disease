-- =============================================================
-- 迁移 V22：清理历史上重复授权的邀请码与冗余绑定量表
-- 规则：同一访视内每个量表只能出现在一个有效邀请码中，且只保留一份对应绑定记录。
-- 1) 已作废归档（status=4）的邀请码连同其绑定的全部量表物理删除，
--    同步清理作答、操作事件、附件、统一结果库记录与审计日志中的外键引用；
-- 2) 有效邀请码的 allowed_sections 仅保留实际绑定到该邀请码的量表，保持原顺序；
-- 3) 修正有效邀请码状态：存在填写中或待补填的绑定量表为使用中(1)，否则已提交(2)；
-- 4) 草稿态(0)量表不再保留打回补填标记。
-- =============================================================

CREATE TEMP TABLE tmp_v22_purged_assessment AS
SELECT a.id
FROM assessment a
JOIN invite_code ic ON ic.id = a.invite_code_id
WHERE ic.status = 4;

CREATE TEMP TABLE tmp_v22_purged_invite AS
SELECT id FROM invite_code WHERE status = 4;

DELETE FROM scale_result sr
USING tmp_v22_purged_assessment p
WHERE sr.response_id = p.id::text;

DELETE FROM scale_response sr
USING tmp_v22_purged_assessment p
WHERE sr.response_id = p.id::text;

DELETE FROM attachment att
USING tmp_v22_purged_assessment p
WHERE att.assessment_id = p.id;

DELETE FROM item_response ir
USING tmp_v22_purged_assessment p
WHERE ir.assessment_id = p.id;

DELETE FROM operation_event oe
USING tmp_v22_purged_assessment p
WHERE oe.assessment_id = p.id;

DELETE FROM assessment a
USING tmp_v22_purged_assessment p
WHERE a.id = p.id;

UPDATE audit_log al
SET actor_ref = NULL
WHERE al.actor_ref IN (SELECT id FROM tmp_v22_purged_invite);

DELETE FROM invite_code ic
USING tmp_v22_purged_invite p
WHERE ic.id = p.id;

DROP TABLE tmp_v22_purged_assessment;
DROP TABLE tmp_v22_purged_invite;

WITH kept AS (
    SELECT ic.id AS invite_code_id,
           COALESCE(jsonb_agg(to_jsonb(sec.value) ORDER BY sec.ord), '[]'::jsonb) AS sections
    FROM invite_code ic
    LEFT JOIN LATERAL (
        SELECT s.value, s.ordinality AS ord
        FROM jsonb_array_elements_text(ic.allowed_sections) WITH ORDINALITY AS s(value, ordinality)
        WHERE EXISTS (
            SELECT 1
            FROM assessment a
            JOIN scale sc ON sc.id = a.scale_id
            WHERE a.invite_code_id = ic.id
              AND sc.scale_code = s.value
        )
    ) sec ON TRUE
    GROUP BY ic.id
)
UPDATE invite_code ic
SET allowed_sections = kept.sections,
    updated_at = now()
FROM kept
WHERE ic.id = kept.invite_code_id
  AND ic.allowed_sections IS DISTINCT FROM kept.sections
  AND jsonb_array_length(kept.sections) > 0;

UPDATE invite_code ic
SET status = CASE
        WHEN EXISTS (
            SELECT 1 FROM assessment a
            WHERE a.invite_code_id = ic.id
              AND (a.status = 0 OR (a.status = 1 AND a.supplement_required = TRUE))
        ) THEN 1
        ELSE 2
    END,
    updated_at = now()
WHERE EXISTS (SELECT 1 FROM assessment a WHERE a.invite_code_id = ic.id)
  AND ic.status <> CASE
        WHEN EXISTS (
            SELECT 1 FROM assessment a
            WHERE a.invite_code_id = ic.id
              AND (a.status = 0 OR (a.status = 1 AND a.supplement_required = TRUE))
        ) THEN 1
        ELSE 2
    END;

UPDATE assessment a
SET supplement_required = FALSE
WHERE a.status = 0 AND a.supplement_required = TRUE;
