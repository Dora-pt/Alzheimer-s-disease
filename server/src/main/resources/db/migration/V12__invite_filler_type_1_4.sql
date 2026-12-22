-- 迁移 V12：邀请码填写者类型扩展到 1–4（受试者/知情者/评估者施测/混合多人）
ALTER TABLE invite_code DROP CONSTRAINT ck_invite_filler_type;
ALTER TABLE invite_code ADD CONSTRAINT ck_invite_filler_type CHECK (filler_type IN (1,2,3,4));
