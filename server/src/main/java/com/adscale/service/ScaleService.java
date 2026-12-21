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
    private final ScaleDefinitionAdapter scaleDefinitionAdapter;

    public List<Map<String, Object>> list() {
        LambdaQueryWrapper<Scale> qw = new LambdaQueryWrapper<>();
        qw.eq(Scale::getStatus, 1).orderByAsc(Scale::getDisplayOrder).orderByAsc(Scale::getScaleCode);
        return scaleMapper.selectList(qw).stream()
                .map(s -> Map.<String, Object>of(
                        "scaleCode", s.getScaleCode(),
                        "scaleName", s.getScaleName(),
                        "scaleVersion", s.getScaleVersion(),
                        "itemCount", s.getItemCount() == null ? 0 : s.getItemCount(),
                        "filler", fillerOf(s)))
                .toList();
    }

    /** 定义中的 filler 填写形式：1受试者自评 2知情者填写 3评估者施测/评定 4混合多人。 */
    @SneakyThrows
    @SuppressWarnings("unchecked")
    public int fillerOf(Scale s) {
        Map<String, Object> def = objectMapper.readValue(internalDefinitionJson(s), Map.class);
        Object filler = def == null ? null : def.get("filler");
        return filler instanceof Number n ? n.intValue() : 3;
    }

    /** 按 version 取定义；不传 version 返回当前生效版本。 */
    public Map<String, Object> get(String scaleCode, String version) {
        Scale s = resolve(scaleCode, version);
        Object definition = parseJson(s.getDefinition());
        if (definition instanceof Map<?, ?> map) {
            @SuppressWarnings("unchecked")
            Map<String, Object> defMap = (Map<String, Object>) map;
            definition = scaleDefinitionAdapter.apply(defMap, s);
        }
        return Map.of(
                "scaleCode", s.getScaleCode(),
                "scaleName", s.getScaleName(),
                "scaleVersion", s.getScaleVersion(),
                "definition", definition);
    }

    /** 返回内部 v1.8 格式的定义 JSON：统一格式自动转换，已是内部格式原样返回。 */
    @SneakyThrows
    public String internalDefinitionJson(Scale s) {
        Object definition = parseJson(s.getDefinition());
        if (definition instanceof Map<?, ?> map) {
            @SuppressWarnings("unchecked")
            Map<String, Object> defMap = (Map<String, Object>) map;
            if (scaleDefinitionAdapter.isNormalized(defMap)) {
                return objectMapper.writeValueAsString(scaleDefinitionAdapter.toInternal(defMap, s));
            }
        }
        return s.getDefinition();
    }

    public List<String> versions(String scaleCode) {
        LambdaQueryWrapper<Scale> qw = new LambdaQueryWrapper<>();
        qw.eq(Scale::getScaleCode, scaleCode).orderByDesc(Scale::getScaleVersion);
        return scaleMapper.selectList(qw).stream().map(Scale::getScaleVersion).toList();
    }

    /** 界值参考（REQ-SCO-06 / Q4）：返回 scoring.norms，仅展示、不自动判定。 */
    @SneakyThrows
    @SuppressWarnings("unchecked")
    public List<Object> norms(String scaleCode, String version) {
        Scale s = resolve(scaleCode, version);
        Map<String, Object> def = objectMapper.readValue(internalDefinitionJson(s), Map.class);
        Map<String, Object> scoring = def.get("scoring") instanceof Map<?, ?> m
                ? (Map<String, Object>) m : null;
        if (scoring != null && scoring.get("norms") instanceof List<?> list) {
            return (List<Object>) list;
        }
        return List.of();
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
