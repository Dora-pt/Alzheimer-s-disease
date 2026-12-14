package com.adscale.service;

import com.adscale.common.BusinessException;
import com.adscale.entity.Scale;
import com.adscale.mapper.ScaleMapper;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.SneakyThrows;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Map;

/**
 * 量表定义读取：按 scaleCode(+version) 取 DSL，列表返回轻量摘要。
 */
@Service
@RequiredArgsConstructor
public class ScaleService {

    private final ScaleMapper scaleMapper;
    private final ObjectMapper objectMapper;

    public List<Map<String, Object>> list() {
        LambdaQueryWrapper<Scale> qw = new LambdaQueryWrapper<>();
        qw.eq(Scale::getStatus, 1).orderByAsc(Scale::getDisplayOrder).orderByAsc(Scale::getScaleCode);
        return scaleMapper.selectList(qw).stream()
                .map(s -> Map.<String, Object>of(
                        "scaleCode", s.getScaleCode(),
                        "scaleName", s.getScaleName(),
                        "scaleVersion", s.getScaleVersion(),
                        "itemCount", s.getItemCount() == null ? 0 : s.getItemCount()))
                .toList();
    }

    /** 按 version 取定义；不传 version 返回当前生效版本。 */
    public Map<String, Object> get(String scaleCode, String version) {
        Scale s = resolve(scaleCode, version);
        return Map.of(
                "scaleCode", s.getScaleCode(),
                "scaleName", s.getScaleName(),
                "scaleVersion", s.getScaleVersion(),
                "definition", parseJson(s.getDefinition()));
    }

    public List<String> versions(String scaleCode) {
        LambdaQueryWrapper<Scale> qw = new LambdaQueryWrapper<>();
        qw.eq(Scale::getScaleCode, scaleCode).orderByDesc(Scale::getScaleVersion);
        return scaleMapper.selectList(qw).stream().map(Scale::getScaleVersion).toList();
    }

    public Scale resolve(String scaleCode, String version) {
        LambdaQueryWrapper<Scale> qw = new LambdaQueryWrapper<>();
        qw.eq(Scale::getScaleCode, scaleCode);
        if (version != null && !version.isBlank()) {
            qw.eq(Scale::getScaleVersion, version);
        } else {
            qw.eq(Scale::getStatus, 1).orderByDesc(Scale::getScaleVersion).last("LIMIT 1");
        }
        Scale s = scaleMapper.selectOne(qw);
        if (s == null) {
            throw BusinessException.notFound("量表不存在");
        }
        return s;
    }

    @SneakyThrows
    private Object parseJson(String json) {
        return json == null ? null : objectMapper.readValue(json, Object.class);
    }
}
