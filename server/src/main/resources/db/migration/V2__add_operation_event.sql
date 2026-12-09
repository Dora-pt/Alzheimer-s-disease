-- =============================================================
-- 老年痴呆症量表输入系统 —— 迁移 V2：操作事件表（TD-001 定稿）
-- 记录：图卡展示、计时开始/暂停/恢复/超时、窗口失焦、退出全屏、
--       条件清空（VALUE_CLEARED_BY_RULE）、中断
-- 分工：答案只存 item_response.value；过程事件一律进本表
-- 幂等：客户端生成 client_event_id，重试不重复入库
-- =============================================================

CREATE TABLE operation_event (
    id              uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    assessment_id   uuid         NOT NULL,
    item_code       varchar(64),
    event_type      varchar(32)  NOT NULL,
    payload         jsonb,
    client_event_id varchar(64),
    occurred_at     timestamptz  NOT NULL,
    received_at     timestamptz  NOT NULL DEFAULT now(),
    CONSTRAINT fk_operation_event_assessment FOREIGN KEY (assessment_id) REFERENCES assessment(id),
    CONSTRAINT ck_operation_event_type CHECK (event_type <> '')
);

CREATE INDEX idx_operation_event_assessment ON operation_event (assessment_id);
CREATE INDEX idx_operation_event_type ON operation_event (event_type);
CREATE UNIQUE INDEX uk_operation_event_client ON operation_event (assessment_id, client_event_id)
    WHERE client_event_id IS NOT NULL;

INSERT INTO dict (dict_type, dict_code, dict_label, sort) VALUES
    ('DICT_OP_EVENT', 'CARD_SHOWN',            '图卡展示', 1),
    ('DICT_OP_EVENT', 'TIMER_START',           '计时开始', 2),
    ('DICT_OP_EVENT', 'TIMER_PAUSE',           '计时暂停', 3),
    ('DICT_OP_EVENT', 'TIMER_RESUME',          '计时恢复', 4),
    ('DICT_OP_EVENT', 'TIMER_TIMEOUT',         '计时超时', 5),
    ('DICT_OP_EVENT', 'FOCUS_LOST',            '窗口失焦', 6),
    ('DICT_OP_EVENT', 'FULLSCREEN_EXIT',       '退出全屏', 7),
    ('DICT_OP_EVENT', 'VALUE_CLEARED_BY_RULE', '条件清空', 8),
    ('DICT_OP_EVENT', 'INTERRUPT',             '中断', 9);
