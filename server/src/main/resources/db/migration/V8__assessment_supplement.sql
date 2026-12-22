-- 迁移 V8：受邀量表打回补填标记（保留已有作答，邀请码恢复可用）
ALTER TABLE assessment ADD COLUMN supplement_required BOOLEAN NOT NULL DEFAULT FALSE;
