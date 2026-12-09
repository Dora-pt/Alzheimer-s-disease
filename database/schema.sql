-- =============================================================
-- 数据库结构快照（只读参考）
--
-- 唯一建库来源：server/src/main/resources/db/migration/V1__init.sql（Flyway）
-- 本文件由 V1 原样拷贝，仅供阅读/DBA 审阅，勿手工修改；结构变更请新增 V2__*.sql
-- 生成日期：2026-12-07　对齐：《03_数据字典》v1.4、ADR-002 v1.1
-- =============================================================

-- =============================================================
-- 老年痴呆症量表输入系统 —— 初始迁移 V1（Flyway 唯一建库来源）
-- 数据库: PostgreSQL 16
-- 对齐: 03_数据字典 v1.4（合并版）§0–§14、ADR-002 v1.1 §4.2/§9.1
-- 主键: uuid gen_random_uuid()；informant 主键名为 informant_id（ADR-002）
-- 命名: 唯一 uk_ / 索引 idx_ / 外键 fk_ / 检查 ck_；uq_ 前缀已废止
-- database/schema.sql 为本脚本的同源快照，仅作阅读用，勿手工改
-- =============================================================

-- ---------- 1. site ----------
CREATE TABLE site (
    id         uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    site_code  varchar(16)  NOT NULL,
    site_name  varchar(128) NOT NULL,
    status     smallint     NOT NULL DEFAULT 1,
    CONSTRAINT uk_site_code UNIQUE (site_code)
);

-- ---------- 2. sys_user ----------
CREATE TABLE sys_user (
    id             uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    username       varchar(64)  NOT NULL,
    password_hash  varchar(255) NOT NULL,
    real_name      varchar(64),
    site_id        uuid         NOT NULL,
    status         smallint     NOT NULL DEFAULT 1,
    last_login_at  timestamptz,
    CONSTRAINT uk_sys_user_username UNIQUE (username),
    CONSTRAINT fk_sys_user_site FOREIGN KEY (site_id) REFERENCES site(id)
);

-- ---------- 3. sys_role ----------
CREATE TABLE sys_role (
    id         uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    role_code  varchar(32) NOT NULL,      -- ADMIN / ASSESSOR
    role_name  varchar(64) NOT NULL,
    CONSTRAINT uk_sys_role_role_code UNIQUE (role_code)
);

-- ---------- 4. user_role ----------
CREATE TABLE user_role (
    id       uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id  uuid NOT NULL,
    role_id  uuid NOT NULL,
    CONSTRAINT uk_user_role_user_role UNIQUE (user_id, role_id),
    CONSTRAINT fk_user_role_sys_user FOREIGN KEY (user_id) REFERENCES sys_user(id),
    CONSTRAINT fk_user_role_sys_role FOREIGN KEY (role_id) REFERENCES sys_role(id)
);

-- ---------- 5. subject ----------
CREATE TABLE subject (
    id              uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    subject_no      varchar(32)  NOT NULL,
    site_id         uuid         NOT NULL,
    name            varchar(64)  NOT NULL,
    name_py         varchar(32),
    gender          smallint     NOT NULL,
    birth_date      date,
    id_card_no      text,                          -- AES-GCM 密文(base64)
    phone           varchar(32),
    phone2          varchar(32),
    wechat          varchar(64),
    education_years smallint,
    edu_level       smallint,
    occupation      smallint,
    work_type       smallint,
    marital_status  smallint,
    address         text,
    height_cm       numeric(5,1),
    weight_kg       numeric(5,1),
    case_source     smallint,
    diagnosis_code  smallint,
    subject_status  smallint     NOT NULL DEFAULT 1,
    enroll_date     date,
    remark          varchar(512),
    created_by      uuid         NOT NULL,
    updated_by      uuid,
    created_at      timestamptz  NOT NULL DEFAULT now(),
    updated_at      timestamptz  NOT NULL DEFAULT now(),
    version         integer      NOT NULL DEFAULT 1,
    is_deleted      boolean      NOT NULL DEFAULT false,
    CONSTRAINT uk_subject_site_no UNIQUE (site_id, subject_no),
    CONSTRAINT fk_subject_site FOREIGN KEY (site_id) REFERENCES site(id),
    CONSTRAINT fk_subject_sys_user_created_by FOREIGN KEY (created_by) REFERENCES sys_user(id),
    CONSTRAINT fk_subject_sys_user_updated_by FOREIGN KEY (updated_by) REFERENCES sys_user(id),
    CONSTRAINT ck_subject_gender CHECK (gender IN (1,2)),
    CONSTRAINT ck_subject_birth_date CHECK (birth_date IS NULL OR birth_date <= CURRENT_DATE),
    CONSTRAINT ck_subject_edu CHECK (education_years BETWEEN 0 AND 30),
    CONSTRAINT ck_subject_height CHECK (height_cm > 0),
    CONSTRAINT ck_subject_weight CHECK (weight_kg > 0),
    CONSTRAINT ck_subject_phone CHECK (phone IS NULL OR phone ~ '^[0-9]{11}$'),
    CONSTRAINT ck_subject_phone2 CHECK (phone2 IS NULL OR phone2 ~ '^[0-9]{11}$')
);
CREATE INDEX idx_subject_name_py ON subject(name_py);
CREATE INDEX idx_subject_diagnosis_code ON subject(diagnosis_code);
CREATE INDEX idx_subject_status ON subject(subject_status);

-- ---------- 6. informant ----------
CREATE TABLE informant (
    informant_id  uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    subject_id    uuid         NOT NULL,
    name          varchar(64),
    relation_code varchar(16)  NOT NULL,           -- 字典 DICT_RELATION
    phone_cipher  text,
    live_together boolean,
    is_primary    boolean      NOT NULL DEFAULT false,
    created_by    uuid         NOT NULL,
    created_at    timestamptz  NOT NULL DEFAULT now(),
    updated_by    uuid,
    updated_at    timestamptz  NOT NULL DEFAULT now(),
    CONSTRAINT fk_informant_subject FOREIGN KEY (subject_id) REFERENCES subject(id),
    CONSTRAINT fk_informant_sys_user_created_by FOREIGN KEY (created_by) REFERENCES sys_user(id),
    CONSTRAINT fk_informant_sys_user_updated_by FOREIGN KEY (updated_by) REFERENCES sys_user(id)
);
CREATE INDEX idx_informant_subject ON informant(subject_id);

-- ---------- 7. visit ----------
CREATE TABLE visit (
    id                     uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    subject_id             uuid     NOT NULL,
    visit_type             smallint NOT NULL,
    visit_no               smallint NOT NULL,      -- 基线=0
    visit_date             date     NOT NULL,
    age_at_visit           smallint,
    planned_followup_date  date,
    status                 smallint NOT NULL DEFAULT 0,
    created_by             uuid     NOT NULL,
    updated_by             uuid,
    created_at             timestamptz NOT NULL DEFAULT now(),
    updated_at             timestamptz NOT NULL DEFAULT now(),
    version                integer  NOT NULL DEFAULT 1,
    CONSTRAINT uk_visit_subject_no UNIQUE (subject_id, visit_no),
    CONSTRAINT fk_visit_subject FOREIGN KEY (subject_id) REFERENCES subject(id),
    CONSTRAINT fk_visit_sys_user_created_by FOREIGN KEY (created_by) REFERENCES sys_user(id),
    CONSTRAINT fk_visit_sys_user_updated_by FOREIGN KEY (updated_by) REFERENCES sys_user(id),
    CONSTRAINT ck_visit_type CHECK (visit_type IN (1,2)),
    CONSTRAINT ck_visit_status CHECK (status IN (0,1,2,3))
);
CREATE INDEX idx_visit_subject ON visit(subject_id);

-- ---------- 8. scale ----------
CREATE TABLE scale (
    id             uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    scale_code     varchar(32)  NOT NULL,
    scale_name     varchar(128) NOT NULL,
    scale_version  varchar(16)  NOT NULL DEFAULT '1.0',
    definition     jsonb        NOT NULL,
    status         smallint     NOT NULL DEFAULT 1,
    effective_from date,
    effective_to   date,
    category       smallint,
    item_count     integer,
    score_min      numeric(10,2),
    score_max      numeric(10,2),
    display_order  smallint,
    created_by     uuid         NOT NULL,
    created_at     timestamptz  NOT NULL DEFAULT now(),
    updated_at     timestamptz  NOT NULL DEFAULT now(),
    -- 仅复合唯一键；不能单独 UNIQUE(scale_code)，否则第二版本插不进去
    CONSTRAINT uk_scale_code_version UNIQUE (scale_code, scale_version),
    CONSTRAINT fk_scale_sys_user_created_by FOREIGN KEY (created_by) REFERENCES sys_user(id)
);
CREATE INDEX idx_scale_definition ON scale USING GIN (definition);

-- ---------- 9. invite_code ----------
CREATE TABLE invite_code (
    id               uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    code             varchar(32) NOT NULL,
    site_id          uuid        NOT NULL,
    subject_id       uuid        NOT NULL,
    visit_id         uuid        NOT NULL,                        -- 绑定访视
    informant_id     uuid,
    allowed_sections jsonb       NOT NULL,                        -- 授权节/量表编码
    filler_type      smallint    NOT NULL,                        -- 1受试者 2知情者
    status           smallint    NOT NULL DEFAULT 0,              -- 0未领取 1使用中 2已提交 3已过期 4已作废
    expires_at       timestamptz NOT NULL DEFAULT (now() + interval '24 hours'),
    used_at          timestamptz,
    created_by       uuid        NOT NULL,
    created_at       timestamptz NOT NULL DEFAULT now(),
    updated_at       timestamptz NOT NULL DEFAULT now(),
    CONSTRAINT uk_invite_code UNIQUE (code),
    CONSTRAINT fk_invite_code_site FOREIGN KEY (site_id) REFERENCES site(id),
    CONSTRAINT fk_invite_code_subject FOREIGN KEY (subject_id) REFERENCES subject(id),
    CONSTRAINT fk_invite_code_visit FOREIGN KEY (visit_id) REFERENCES visit(id),
    CONSTRAINT fk_invite_code_informant FOREIGN KEY (informant_id) REFERENCES informant(informant_id),
    CONSTRAINT fk_invite_code_sys_user_created_by FOREIGN KEY (created_by) REFERENCES sys_user(id),
    CONSTRAINT ck_invite_filler_type CHECK (filler_type IN (1,2)),
    CONSTRAINT ck_invite_status CHECK (status IN (0,1,2,3,4))
);
CREATE INDEX idx_invite_subject ON invite_code(subject_id);

-- ---------- 10. assessment ----------
CREATE TABLE assessment (
    id                uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    subject_id        uuid         NOT NULL,
    visit_id          uuid         NOT NULL,
    scale_id          uuid         NOT NULL,
    scale_version     varchar(16)  NOT NULL,
    rater_id          uuid,
    informant_id      uuid,
    informant_present boolean,
    filled_by_role    smallint     NOT NULL DEFAULT 3,
    filled_by         uuid,
    invite_code_id    uuid,
    entered_by        uuid,
    entered_by_role   varchar(16),
    status            smallint     NOT NULL DEFAULT 0,
    total_score       numeric(10,2),
    sub_scores        jsonb,
    result_level      varchar(32),
    calc_detail       jsonb,
    calc_status       smallint,                                   -- 0未计分 1自动 2人工覆盖 3失败；可空
    manual_score      numeric(10,2),
    override_reason   varchar(256),
    item_done_count   integer,
    item_total_count  integer,
    started_at        timestamptz,
    ended_at          timestamptz,
    created_by        uuid         NOT NULL,
    updated_by        uuid,
    created_at        timestamptz  NOT NULL DEFAULT now(),
    updated_at        timestamptz  NOT NULL DEFAULT now(),
    version           integer      NOT NULL DEFAULT 1,
    CONSTRAINT uk_assessment_visit_scale UNIQUE (visit_id, scale_id),
    CONSTRAINT fk_assessment_subject FOREIGN KEY (subject_id) REFERENCES subject(id),
    CONSTRAINT fk_assessment_visit FOREIGN KEY (visit_id) REFERENCES visit(id),
    CONSTRAINT fk_assessment_scale FOREIGN KEY (scale_id) REFERENCES scale(id),
    CONSTRAINT fk_assessment_sys_user_rater FOREIGN KEY (rater_id) REFERENCES sys_user(id),
    CONSTRAINT fk_assessment_informant FOREIGN KEY (informant_id) REFERENCES informant(informant_id),
    CONSTRAINT fk_assessment_invite_code FOREIGN KEY (invite_code_id) REFERENCES invite_code(id),
    CONSTRAINT fk_assessment_sys_user_entered_by FOREIGN KEY (entered_by) REFERENCES sys_user(id),
    CONSTRAINT fk_assessment_sys_user_created_by FOREIGN KEY (created_by) REFERENCES sys_user(id),
    CONSTRAINT fk_assessment_sys_user_updated_by FOREIGN KEY (updated_by) REFERENCES sys_user(id),
    CONSTRAINT ck_assessment_filled_by_role CHECK (filled_by_role IN (1,2,3,4)),
    CONSTRAINT ck_assessment_status CHECK (status IN (0,1,2,3)),
    CONSTRAINT ck_assessment_calc_status CHECK (calc_status IN (0,1,2,3)),
    CONSTRAINT ck_assessment_override CHECK (calc_status <> 2 OR (override_reason IS NOT NULL AND manual_score IS NOT NULL))
);
CREATE INDEX idx_assessment_subject ON assessment(subject_id);
CREATE INDEX idx_assessment_visit ON assessment(visit_id);
CREATE INDEX idx_assessment_scale ON assessment(scale_id);
CREATE INDEX idx_assessment_informant ON assessment(informant_id);

-- ---------- 11. item_response ----------
CREATE TABLE item_response (
    id            uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    assessment_id uuid         NOT NULL,
    item_code     varchar(64)  NOT NULL,
    value         jsonb,                                   -- 可空：NA 存 NULL
    option_code   text,
    score         numeric(10,2),
    is_na         boolean      NOT NULL DEFAULT false,
    na_note       varchar(128),
    entered_by    uuid,
    recorded_at   timestamptz  NOT NULL DEFAULT now(),
    updated_at    timestamptz  NOT NULL DEFAULT now(),
    CONSTRAINT uk_item_response_assessment_item UNIQUE (assessment_id, item_code),
    CONSTRAINT fk_item_response_assessment FOREIGN KEY (assessment_id) REFERENCES assessment(id),
    CONSTRAINT fk_item_response_sys_user_entered_by FOREIGN KEY (entered_by) REFERENCES sys_user(id),
    CONSTRAINT ck_item_na_score CHECK (is_na = false OR score IS NULL)
);
CREATE INDEX idx_item_response_assessment ON item_response(assessment_id);
CREATE INDEX idx_item_response_item ON item_response(item_code);
CREATE INDEX idx_item_response_option ON item_response(option_code);

-- ---------- 12. attachment ----------
CREATE TABLE attachment (
    id            uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    assessment_id uuid        NOT NULL,
    item_code     varchar(64) NOT NULL,
    file_type     varchar(16) NOT NULL,
    storage_path  text        NOT NULL,
    created_at    timestamptz NOT NULL DEFAULT now(),
    CONSTRAINT fk_attachment_assessment FOREIGN KEY (assessment_id) REFERENCES assessment(id),
    CONSTRAINT ck_attachment_file_type CHECK (file_type IN ('png','jpg'))
);

-- ---------- 13. audit_log ----------
CREATE TABLE audit_log (
    id             uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    table_name     varchar(64) NOT NULL,
    row_id         uuid        NOT NULL,
    action         varchar(16) NOT NULL,
    actor_type     smallint    NOT NULL,          -- 1账号用户 2邀请码填写者
    operator_id    uuid,
    actor_ref      uuid,
    filled_by_role smallint,
    entered_by     uuid,
    old_value      jsonb,
    new_value      jsonb,
    created_at     timestamptz NOT NULL DEFAULT now(),
    CONSTRAINT fk_audit_log_sys_user_operator FOREIGN KEY (operator_id) REFERENCES sys_user(id),
    CONSTRAINT fk_audit_log_invite_code FOREIGN KEY (actor_ref) REFERENCES invite_code(id),
    CONSTRAINT fk_audit_log_sys_user_entered_by FOREIGN KEY (entered_by) REFERENCES sys_user(id)
);
CREATE INDEX idx_audit_log_row ON audit_log(table_name, row_id);

-- ---------- 14. sync_log（二期） ----------
CREATE TABLE sync_log (
    id         uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    site_id    uuid,
    batch_no   varchar(64),
    direction  varchar(8),
    status     smallint,
    detail     jsonb,
    created_at timestamptz NOT NULL DEFAULT now(),
    CONSTRAINT fk_sync_log_site FOREIGN KEY (site_id) REFERENCES site(id)
);

-- ---------- 15. dict ----------
CREATE TABLE dict (
    id         uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    dict_type  varchar(32) NOT NULL,
    dict_code  varchar(32) NOT NULL,
    dict_label varchar(64) NOT NULL,
    sort       smallint     NOT NULL DEFAULT 0,
    CONSTRAINT uk_dict_type_code UNIQUE (dict_type, dict_code)
);

-- =============================================================
-- DB-01 触发器：访视锁定(status=3)后，其下 assessment 与 item_response 不可改
-- DELETE 时 NEW 未赋值，必须 RETURN OLD，否则删除被静默吞掉
-- =============================================================
CREATE OR REPLACE FUNCTION check_visit_locked() RETURNS trigger AS $$
DECLARE
    v_assessment_id uuid;
    v_status smallint;
BEGIN
    v_assessment_id := COALESCE(NEW.assessment_id, OLD.assessment_id);
    SELECT v.status INTO v_status
    FROM visit v
    JOIN assessment a ON a.visit_id = v.id
    WHERE a.id = v_assessment_id;
    IF v_status = 3 THEN
        RAISE EXCEPTION '访视已锁定，禁止修改作答';
    END IF;
    IF TG_OP = 'DELETE' THEN
        RETURN OLD;
    END IF;
    RETURN NEW;
END;
$$ LANGUAGE plpgsql;

CREATE OR REPLACE FUNCTION check_assessment_visit_locked() RETURNS trigger AS $$
DECLARE
    v_visit_id uuid;
    v_status smallint;
BEGIN
    v_visit_id := COALESCE(NEW.visit_id, OLD.visit_id);
    SELECT status INTO v_status FROM visit WHERE id = v_visit_id;
    IF v_status = 3 THEN
        RAISE EXCEPTION '访视已锁定，禁止修改量表实例';
    END IF;
    IF TG_OP = 'DELETE' THEN
        RETURN OLD;
    END IF;
    RETURN NEW;
END;
$$ LANGUAGE plpgsql;

DROP TRIGGER IF EXISTS trg_item_response_visit_locked ON item_response;
CREATE TRIGGER trg_item_response_visit_locked
    BEFORE INSERT OR UPDATE OR DELETE ON item_response
    FOR EACH ROW EXECUTE FUNCTION check_visit_locked();

DROP TRIGGER IF EXISTS trg_assessment_visit_locked ON assessment;
CREATE TRIGGER trg_assessment_visit_locked
    BEFORE INSERT OR UPDATE OR DELETE ON assessment
    FOR EACH ROW EXECUTE FUNCTION check_assessment_visit_locked();

-- =============================================================
-- 种子数据
-- =============================================================
INSERT INTO sys_role (role_code, role_name) VALUES
    ('ADMIN',    '管理员'),
    ('ASSESSOR', '评估者');

INSERT INTO dict (dict_type, dict_code, dict_label, sort) VALUES
    ('DICT_SEX',          '1', '男', 1),
    ('DICT_SEX',          '2', '女', 2),
    ('DICT_RELATION',     '1', '配偶', 1),
    ('DICT_RELATION',     '2', '子女', 2),
    ('DICT_RELATION',     '3', '兄弟姐妹', 3),
    ('DICT_RELATION',     '4', '朋友', 4),
    ('DICT_RELATION',     '5', '其他', 5),
    ('DICT_EDU_LEVEL',    '1', '文盲', 1),
    ('DICT_EDU_LEVEL',    '2', '小学', 2),
    ('DICT_EDU_LEVEL',    '3', '初中', 3),
    ('DICT_EDU_LEVEL',    '4', '高中/中专', 4),
    ('DICT_EDU_LEVEL',    '5', '大专及以上', 5),
    ('DICT_SUBJ_STATUS',  '1', '在组', 1),
    ('DICT_SUBJ_STATUS',  '2', '随访中', 2),
    ('DICT_SUBJ_STATUS',  '3', '已退出', 3),
    ('DICT_SUBJ_STATUS',  '4', '已完成', 4),
    ('DICT_INVITE_STATUS','0', '未领取', 0),
    ('DICT_INVITE_STATUS','1', '使用中', 1),
    ('DICT_INVITE_STATUS','2', '已提交', 2),
    ('DICT_INVITE_STATUS','3', '已过期', 3),
    ('DICT_INVITE_STATUS','4', '已作废', 4),
    ('DICT_CALC_STATUS',  '0', '未计分', 0),
    ('DICT_CALC_STATUS',  '1', '自动计分', 1),
    ('DICT_CALC_STATUS',  '2', '人工覆盖', 2),
    ('DICT_CALC_STATUS',  '3', '计分失败', 3);

-- =============================================================
-- V2 追加：操作事件表（TD-001 定稿，与 V2__add_operation_event.sql 同源）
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
