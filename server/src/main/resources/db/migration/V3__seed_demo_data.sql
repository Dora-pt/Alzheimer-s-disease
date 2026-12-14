-- =============================================================
-- 迁移 V3：演示种子数据（仅本机开发，禁止部署）
-- 目的：让 created_by FK 可解析 + 主流程（登录→建受试者→录 MMSE）可跑通
-- 占位账号与 UserDetailsServiceImpl 的固定 UUID 保持一致
-- =============================================================

-- 中心（与 UserDetailsServiceImpl.DEMO_SITE_ID 一致）
INSERT INTO site (id, site_code, site_name, status) VALUES
    ('00000000-0000-0000-0000-000000000001', 'DEMO', '演示中心', 1)
ON CONFLICT (id) DO NOTHING;

-- 演示用户（与 UserDetailsServiceImpl 的 DEMO_ADMIN/ASSESSOR_USER_ID 一致）
-- 密码列仅占位：登录仍走内存 UserDetailsServiceImpl，接入 sys_user 后改为真实 BCrypt
INSERT INTO sys_user (id, username, password_hash, real_name, site_id, status) VALUES
    ('00000000-0000-0000-0000-000000000011', 'admin',    'PLACEHOLDER_NOT_USED', '管理员', '00000000-0000-0000-0000-000000000001', 1),
    ('00000000-0000-0000-0000-000000000012', 'assessor', 'PLACEHOLDER_NOT_USED', '评估者', '00000000-0000-0000-0000-000000000001', 1)
ON CONFLICT (id) DO NOTHING;

-- 用户-角色关联（role_id 来自 V1 种子，按 role_code 回填）
INSERT INTO user_role (user_id, role_id)
SELECT u.id, r.id FROM sys_user u, sys_role r
WHERE u.username = 'admin' AND r.role_code = 'ADMIN'
ON CONFLICT (user_id, role_id) DO NOTHING;

INSERT INTO user_role (user_id, role_id)
SELECT u.id, r.id FROM sys_user u, sys_role r
WHERE u.username = 'assessor' AND r.role_code = 'ASSESSOR'
ON CONFLICT (user_id, role_id) DO NOTHING;

-- 量表占位定义（真实定义由 R2 元数据文件经 ADMIN 导入，此处仅保证主流程可跑）
INSERT INTO scale (scale_code, scale_name, scale_version, definition, status, category, item_count, score_min, score_max, display_order, created_by) VALUES
    ('H2-MMSE', '简明精神状态检查', '1.0',
     '{"title":"简明精神状态检查 MMSE","scaleCode":"H2-MMSE","version":"1.0","items":[{"code":"MMSE.2.1","label":"现在是哪一年","type":"radio","options":[{"code":"1","label":"正确","score":1},{"code":"0","label":"错误","score":0}],"required":true}]}',
     1, 2, 30, 0, 30, 1, '00000000-0000-0000-0000-000000000011'),
    ('H7-GDS', '老年抑郁量表', '1.0',
     '{"title":"老年抑郁量表 GDS","scaleCode":"H7-GDS","version":"1.0","items":[{"code":"GDS.01","label":"你对你的生活基本满意吗？","type":"radio","options":[{"code":"Y","label":"是","score":0},{"code":"N","label":"否","score":1}],"required":true}]}',
     1, 3, 15, 0, 15, 2, '00000000-0000-0000-0000-000000000011')
ON CONFLICT (scale_code, scale_version) DO NOTHING;
