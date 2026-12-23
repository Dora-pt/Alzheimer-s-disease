-- 同一访视同一量表只允许一份实例：提交后如需修改复用原记录打回，不新建
CREATE UNIQUE INDEX IF NOT EXISTS uk_assessment_visit_scale ON assessment (visit_id, scale_id);
