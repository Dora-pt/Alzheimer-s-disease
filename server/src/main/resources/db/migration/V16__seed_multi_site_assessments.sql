-- =============================================================
-- 迁移 V16：多医院演示病人（V15）的基线访视评估量表（合成数据）
-- 每名新病人 10 份：评估者施测 5 份 + 受试者自评 2 份 + 知情者填写 3 份
-- 评估负责人（rater_id）取访视创建人，即所属医院的评估员
-- =============================================================

INSERT INTO assessment (id, subject_id, visit_id, scale_id, scale_version, rater_id, filled_by_role, entered_by, status, item_done_count, item_total_count, created_by, created_at, updated_at, version)
SELECT gen_random_uuid(),
       v.subject_id,
       v.id,
       s.id,
       s.scale_version,
       v.created_by,
       CASE WHEN (s.definition->>'filler')::int BETWEEN 1 AND 3 THEN (s.definition->>'filler')::int ELSE 3 END,
       CASE WHEN (s.definition->>'filler')::int IN (1, 2) THEN v.created_by ELSE NULL END,
       0,
       0,
       s.item_count,
       v.created_by,
       now(),
       now(),
       1
FROM visit v
JOIN scale s ON s.status = 1
WHERE v.id IN (
    '00000000-0000-0000-0000-000000000031',
    '00000000-0000-0000-0000-000000000032',
    '00000000-0000-0000-0000-000000000033',
    '00000000-0000-0000-0000-000000000034',
    '00000000-0000-0000-0000-000000000035',
    '00000000-0000-0000-0000-000000000036'
)
AND s.scale_code IN (
    'H2-MMSE', 'H3-AVLT', 'H4-VFT', 'CDR', 'H15-MOCA',
    'SCD-A', 'H7-GDS',
    'H9-FAQ', 'H11-ECOG', 'H10-NPI'
)
ON CONFLICT (visit_id, scale_id) DO NOTHING;
