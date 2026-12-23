DELETE FROM item_response ir USING assessment a
WHERE ir.assessment_id = a.id AND a.status = 0 AND a.invite_code_id IS NOT NULL
  AND COALESCE(a.item_done_count, 0) = 0;

DELETE FROM operation_event oe USING assessment a
WHERE oe.assessment_id = a.id AND a.status = 0 AND a.invite_code_id IS NOT NULL
  AND COALESCE(a.item_done_count, 0) = 0;

DELETE FROM assessment a
WHERE a.status = 0 AND a.invite_code_id IS NOT NULL
  AND COALESCE(a.item_done_count, 0) = 0;
