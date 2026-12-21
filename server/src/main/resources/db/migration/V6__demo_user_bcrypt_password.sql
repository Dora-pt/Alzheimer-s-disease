-- =============================================================
-- 迁移 V6：演示账号启用真实 BCrypt 口令
-- 登录已切换为 sys_user 查库认证，替换 V3 的占位口令
-- =============================================================
UPDATE sys_user
SET password_hash = '$2a$10$RtPl8PfjkFmumqxh3okoVuwFMt0BgBiYLeCBDT96TzP4lXOhcG8E.'
WHERE username = 'admin' AND password_hash = 'PLACEHOLDER_NOT_USED';

UPDATE sys_user
SET password_hash = '$2a$10$A1P5usWJTWVLlsybwu.flOvBAEIdam.MyNpaJ/a2nbbE4UC48oj4m'
WHERE username = 'assessor' AND password_hash = 'PLACEHOLDER_NOT_USED';
