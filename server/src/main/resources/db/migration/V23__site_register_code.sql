-- =============================================================
-- 迁移 V23：医院注册码改为按中心独立配置
-- 每个中心（医院）拥有自己的注册码，注册时须同时选择所属中心并填写该中心注册码；
-- 已存在的中心按中心编码生成初始注册码，管理员可在中心管理页查看、复制或重置。
-- =============================================================

ALTER TABLE site ADD COLUMN register_code VARCHAR(64);

UPDATE site SET register_code = 'ADSCALE-' || UPPER(site_code) || '-2026' WHERE register_code IS NULL;

ALTER TABLE site ALTER COLUMN register_code SET NOT NULL;

CREATE UNIQUE INDEX uk_site_register_code ON site (register_code);
