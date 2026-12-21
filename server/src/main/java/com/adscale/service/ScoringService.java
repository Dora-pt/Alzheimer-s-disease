package com.adscale.service;

import com.adscale.common.BusinessException;
import com.adscale.entity.Assessment;
import com.adscale.entity.ItemResponse;
import com.adscale.entity.Scale;
import com.adscale.mapper.AssessmentMapper;
import com.adscale.mapper.ItemResponseMapper;
import com.adscale.mapper.ScaleMapper;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.SneakyThrows;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;

/**
 * 单表自动计分（《量表元数据规范 v1.8》§8）：
 * sum/reverse 只累计 options[].score，无选项条目不自动计入；
 * NA 条目剔除（REQ-SCO-07）；缺项不计分、不静默按 0；norms 仅参考不判定（REQ-SCO-06）；
 * rule（CDR）一期只录不计；计分异常记 calc_status=3，不影响提交本身。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ScoringService {

    public static final String ERR_DEFINITION_INVALID = "SCORING_DEFINITION_INVALID";
    public static final String ERR_FORMULA_INVALID = "SCORING_FORMULA_INVALID";

    private final ObjectMapper objectMapper;
    private final ScaleMapper scaleMapper;
    private final ScaleService scaleService;
    private final ItemResponseMapper itemResponseMapper;
    private final AssessmentMapper assessmentMapper;

    /** calcStatus 取数据字典 DICT_CALC_STATUS：0未计分 1自动计分 3计分失败。 */
    public record Outcome(BigDecimal totalScore, String calcDetail, int calcStatus) {
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public Outcome scoreOnSubmit(Assessment assessment) {
        Outcome outcome;
        try {
            Scale scale = scaleMapper.selectById(assessment.getScaleId());
            if (scale == null) {
                throw new IllegalStateException("量表不存在：" + assessment.getScaleId());
            }
            String definitionJson = scaleService.internalDefinitionJson(scale);
            List<ItemResponse> responses = itemResponseMapper.selectList(new LambdaQueryWrapper<ItemResponse>()
                    .eq(ItemResponse::getAssessmentId, assessment.getId()));
            outcome = compute(definitionJson, responses);
        } catch (Exception e) {
            log.warn("自动计分失败 assessmentId={} reason={}", assessment.getId(), e.getMessage());
            outcome = failed(e);
        }
        assessmentMapper.update(null, new LambdaUpdateWrapper<Assessment>()
                .eq(Assessment::getId, assessment.getId())
                .set(Assessment::getTotalScore, outcome.totalScore())
                .set(Assessment::getCalcDetail, outcome.calcDetail())
                .set(Assessment::getCalcStatus, outcome.calcStatus()));
        return outcome;
    }

    @SneakyThrows
    public Outcome compute(String definitionJson, List<ItemResponse> responses) {
        Map<String, Object> def = readMap(definitionJson);
        Map<String, Object> scoring = asMap(def.get("scoring"));
        if (scoring == null) {
            return unscored("v1.8-none", null);
        }
        Object modeValue = scoring.get("mode");
        if (!(modeValue instanceof String mode) || mode.isBlank()) {
            throw definitionInvalid("scoring.mode 缺失");
        }
        if ("none".equals(mode)) {
            return unscored("v1.8-none", null);
        }
        if ("rule".equals(mode)) {
            return unscored("v1.8-rule", "rule 模式一期只录不计");
        }
        if (!"sum".equals(mode) && !"reverse".equals(mode) && !"formula".equals(mode)) {
            throw definitionInvalid("未知计分模式 " + mode);
        }

        Map<String, Map<String, Object>> itemByCode = indexItems(def);
        Set<String> scoredOptionCodes = new LinkedHashSet<>();
        for (Map.Entry<String, Map<String, Object>> e : itemByCode.entrySet()) {
            if (hasScoredOptions(e.getValue())) {
                scoredOptionCodes.add(e.getKey());
            }
        }
        Map<String, ItemResponse> responseByItem = new LinkedHashMap<>();
        for (ItemResponse r : responses) {
            responseByItem.put(r.getItemCode(), r);
        }
        Map<String, Double> optionScores = new LinkedHashMap<>();
        Set<String> optionNa = new LinkedHashSet<>();
        Set<String> optionMissing = new LinkedHashSet<>();
        for (String code : scoredOptionCodes) {
            ItemResponse resp = responseByItem.get(code);
            if (resp != null && Boolean.TRUE.equals(resp.getIsNa())) {
                optionNa.add(code);
                continue;
            }
            Double score = resp == null ? null : optionScore(itemByCode.get(code), resp);
            if (score == null) {
                optionMissing.add(code);
            } else {
                optionScores.put(code, score);
            }
        }
        Map<String, Double> numberValues = new LinkedHashMap<>();
        Set<String> numberMissing = new LinkedHashSet<>();
        for (Map.Entry<String, Map<String, Object>> e : itemByCode.entrySet()) {
            String code = e.getKey();
            if (scoredOptionCodes.contains(code) || !"number".equals(e.getValue().get("type"))) {
                continue;
            }
            ItemResponse resp = responseByItem.get(code);
            Double value = resp == null || Boolean.TRUE.equals(resp.getIsNa()) ? null : numberValue(resp);
            if (value == null) {
                numberMissing.add(code);
            } else {
                numberValues.put(code, value);
            }
        }

        Set<String> scope = scopeItems(scoring, itemByCode.keySet());
        List<String> scopedOptionCodes = new ArrayList<>();
        for (String code : scope) {
            if (scoredOptionCodes.contains(code)) {
                scopedOptionCodes.add(code);
            }
        }
        String engine = "v1.8-" + mode;

        if ("formula".equals(mode)) {
            return formula(scoring, engine, scopedOptionCodes, scoredOptionCodes, itemByCode,
                    optionScores, optionNa, optionMissing, numberValues, numberMissing);
        }

        Set<String> reverseItems = Set.of();
        if ("reverse".equals(mode)) {
            if (scoring.get("reverseItems") == null) {
                throw definitionInvalid("reverse 模式缺少 reverseItems");
            }
            reverseItems = stringSet(scoring.get("reverseItems"));
            for (String code : reverseItems) {
                if (!scopedOptionCodes.contains(code)) {
                    throw definitionInvalid("reverseItems 必须为 items 中的可计分条目：" + code);
                }
            }
        }
        List<String> missing = scopedOptionCodes.stream().filter(optionMissing::contains).toList();
        if (!missing.isEmpty()) {
            return incomplete(engine, missing);
        }
        List<String> steps = new ArrayList<>();
        List<String> na = new ArrayList<>();
        double total = 0;
        int counted = 0;
        for (String code : scopedOptionCodes) {
            if (optionNa.contains(code)) {
                na.add(code);
                continue;
            }
            double v = optionScores.get(code);
            if (reverseItems.contains(code)) {
                v = 1 - v;
                steps.add("反向条目 " + code + "：1 - " + num(optionScores.get(code)) + " = " + num(v));
            }
            total += v;
            counted++;
        }
        steps.add(mode + " 累计 " + counted + " 个条目"
                + (na.isEmpty() ? "" : "（NA 剔除 " + na.size() + " 项：" + String.join("、", na) + "）")
                + "，合计 " + num(total));
        return scored(engine, mode, total, steps);
    }

    private Outcome formula(Map<String, Object> scoring, String engine, List<String> scopedOptionCodes,
                            Set<String> scoredOptionCodes, Map<String, Map<String, Object>> itemByCode,
                            Map<String, Double> optionScores, Set<String> optionNa, Set<String> optionMissing,
                            Map<String, Double> numberValues, Set<String> numberMissing) {
        Object exprValue = scoring.get("formula");
        if (!(exprValue instanceof String expr) || expr.isBlank()) {
            throw definitionInvalid("formula 模式缺少 formula");
        }
        List<String> missing = scopedOptionCodes.stream().filter(optionMissing::contains).toList();
        if (!missing.isEmpty()) {
            return incomplete(engine, missing);
        }
        double sumValue = 0;
        List<String> na = new ArrayList<>();
        for (String code : scopedOptionCodes) {
            if (optionNa.contains(code)) {
                na.add(code);
            } else {
                sumValue += optionScores.get(code);
            }
        }
        Function<String, Double> resolver = code -> {
            Map<String, Object> item = itemByCode.get(code);
            if (item == null) {
                throw formulaInvalid("公式引用了未知条目 " + code, expr);
            }
            if (scoredOptionCodes.contains(code)) {
                if (optionNa.contains(code) || optionMissing.contains(code)) {
                    throw new FormulaIncomplete(code);
                }
                return optionScores.get(code);
            }
            if ("number".equals(item.get("type"))) {
                if (numberMissing.contains(code)) {
                    throw new FormulaIncomplete(code);
                }
                return numberValues.get(code);
            }
            throw definitionInvalid("公式引用了非数值条目 " + code);
        };
        double result;
        try {
            result = new FormulaEvaluator(expr, sumValue, resolver).evaluate();
        } catch (FormulaIncomplete inc) {
            return incomplete(engine, List.of(inc.code));
        }
        List<String> steps = new ArrayList<>();
        if (!na.isEmpty()) {
            steps.add("NA 剔除 " + na.size() + " 项：" + String.join("、", na));
        }
        steps.add("formula " + expr + " = " + num(result) + "（SUM=" + num(sumValue) + "）");
        return scored(engine, "formula", result, steps);
    }

    private Outcome scored(String engine, String mode, double total, List<String> steps) {
        BigDecimal totalScore = BigDecimal.valueOf(total).setScale(2, RoundingMode.HALF_UP);
        Map<String, Object> detail = new LinkedHashMap<>();
        detail.put("engine", engine);
        detail.put("mode", mode);
        detail.put("steps", steps);
        detail.put("output", Map.of("total", totalScore));
        return new Outcome(totalScore, toJson(detail), 1);
    }

    private Outcome unscored(String engine, String note) {
        Map<String, Object> detail = new LinkedHashMap<>();
        detail.put("engine", engine);
        if (note != null) {
            detail.put("note", note);
        }
        return new Outcome(null, toJson(detail), 0);
    }

    private Outcome incomplete(String engine, List<String> missing) {
        Map<String, Object> detail = new LinkedHashMap<>();
        detail.put("engine", engine);
        detail.put("status", "incomplete");
        detail.put("missing", missing);
        return new Outcome(null, toJson(detail), 0);
    }

    private Outcome failed(Exception e) {
        String code = e instanceof BusinessException be ? be.getCode() : e.getClass().getSimpleName();
        Map<String, Object> detail = new LinkedHashMap<>();
        detail.put("engine", "v1.8");
        detail.put("status", "failed");
        detail.put("error", code);
        detail.put("message", e.getMessage());
        return new Outcome(null, toJson(detail), 3);
    }

    // ---------- 条目与作答解析 ----------

    private Map<String, Map<String, Object>> indexItems(Map<String, Object> def) {
        Map<String, Map<String, Object>> out = new LinkedHashMap<>();
        for (Map<String, Object> section : asMapList(def.get("sections"))) {
            for (Map<String, Object> item : asMapList(section.get("items"))) {
                Object code = item.get("code");
                if (!(code instanceof String s) || s.isBlank()) {
                    throw definitionInvalid("条目缺少 code");
                }
                if (out.put(s, item) != null) {
                    throw definitionInvalid("条目码重复：" + s);
                }
            }
        }
        return out;
    }

    private static boolean hasScoredOptions(Map<String, Object> item) {
        for (Map<String, Object> opt : asMapList(item.get("options"))) {
            if (opt.get("score") instanceof Number) {
                return true;
            }
        }
        return false;
    }

    @SneakyThrows
    private Double optionScore(Map<String, Object> item, ItemResponse resp) {
        String optionCode = resp.getOptionCode();
        if ((optionCode == null || optionCode.isBlank()) && resp.getValue() != null) {
            Object parsed = objectMapper.readValue(resp.getValue(), Object.class);
            if (parsed instanceof String s) {
                optionCode = s;
            }
        }
        if (optionCode == null || optionCode.isBlank()) {
            return null;
        }
        for (Map<String, Object> opt : asMapList(item.get("options"))) {
            if (optionCode.equals(String.valueOf(opt.get("code")))) {
                return opt.get("score") instanceof Number n ? n.doubleValue() : null;
            }
        }
        return null;
    }

    @SneakyThrows
    private Double numberValue(ItemResponse resp) {
        if (resp.getValue() == null) {
            return null;
        }
        Object parsed = objectMapper.readValue(resp.getValue(), Object.class);
        return parsed instanceof Number n ? n.doubleValue() : null;
    }

    private Set<String> scopeItems(Map<String, Object> scoring, Set<String> allCodes) {
        Object items = scoring.get("items");
        if ("*".equals(items)) {
            return new LinkedHashSet<>(allCodes);
        }
        if (items instanceof List<?> list) {
            LinkedHashSet<String> out = new LinkedHashSet<>();
            for (Object o : list) {
                String code = String.valueOf(o);
                if (!allCodes.contains(code)) {
                    throw definitionInvalid("scoring.items 引用了未知条目 " + code);
                }
                out.add(code);
            }
            return out;
        }
        throw definitionInvalid("scoring.items 缺失或格式不合法");
    }

    // ---------- 工具 ----------

    @SneakyThrows
    private Map<String, Object> readMap(String json) {
        Map<String, Object> map = objectMapper.readValue(json, Map.class);
        if (map == null) {
            throw definitionInvalid("量表定义为空");
        }
        return map;
    }

    @SneakyThrows
    private String toJson(Object o) {
        return objectMapper.writeValueAsString(o);
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> asMap(Object value) {
        return value instanceof Map<?, ?> m ? (Map<String, Object>) m : null;
    }

    @SuppressWarnings("unchecked")
    private static List<Map<String, Object>> asMapList(Object value) {
        if (!(value instanceof List<?> list)) {
            return List.of();
        }
        List<Map<String, Object>> out = new ArrayList<>();
        for (Object o : list) {
            if (o instanceof Map<?, ?> m) {
                out.add((Map<String, Object>) m);
            }
        }
        return out;
    }

    private static Set<String> stringSet(Object value) {
        if (value instanceof List<?> list) {
            LinkedHashSet<String> set = new LinkedHashSet<>();
            for (Object o : list) {
                set.add(String.valueOf(o));
            }
            return set;
        }
        return Set.of();
    }

    private static String num(double v) {
        return BigDecimal.valueOf(v).stripTrailingZeros().toPlainString();
    }

    private static BusinessException definitionInvalid(String message) {
        return BusinessException.badRequest(ERR_DEFINITION_INVALID, "计分定义不合法：" + message);
    }

    private static BusinessException formulaInvalid(String message, String expr) {
        return BusinessException.badRequest(ERR_FORMULA_INVALID, "公式不合法：" + message + "（" + expr + "）");
    }

    private static final class FormulaIncomplete extends RuntimeException {
        private final String code;

        FormulaIncomplete(String code) {
            super(code, null, false, false);
            this.code = code;
        }
    }

    /**
     * 公式求值：支持 SUM、条目码引用、数字、+ - * / ( )、round()。
     */
    private static final class FormulaEvaluator {

        private final String src;
        private final double sumValue;
        private final Function<String, Double> resolver;
        private int pos;

        FormulaEvaluator(String src, double sumValue, Function<String, Double> resolver) {
            this.src = src;
            this.sumValue = sumValue;
            this.resolver = resolver;
        }

        double evaluate() {
            double v = expr();
            skipWs();
            if (pos != src.length()) {
                fail("公式有多余内容");
            }
            if (!Double.isFinite(v)) {
                fail("计算结果不是有限数");
            }
            return v;
        }

        private double expr() {
            double v = term();
            while (true) {
                skipWs();
                if (peek('+')) {
                    pos++;
                    v += term();
                } else if (peek('-')) {
                    pos++;
                    v -= term();
                } else {
                    break;
                }
            }
            return v;
        }

        private double term() {
            double v = factor();
            while (true) {
                skipWs();
                if (peek('*')) {
                    pos++;
                    v *= factor();
                } else if (peek('/')) {
                    pos++;
                    double divisor = factor();
                    if (divisor == 0) {
                        fail("除数为 0");
                    }
                    v /= divisor;
                } else {
                    break;
                }
            }
            return v;
        }

        private double factor() {
            skipWs();
            if (pos >= src.length()) {
                fail("公式不完整");
            }
            char c = src.charAt(pos);
            if (c == '(') {
                pos++;
                double v = expr();
                skipWs();
                expect(')');
                return v;
            }
            if (c == '-') {
                pos++;
                return -factor();
            }
            if (c == '+') {
                pos++;
                return factor();
            }
            if (Character.isDigit(c) || c == '.') {
                return number();
            }
            String ident = identifier();
            if (ident.isEmpty()) {
                fail("无法识别的字符 '" + c + "'");
            }
            if ("round".equals(ident)) {
                skipWs();
                expect('(');
                double v = expr();
                skipWs();
                expect(')');
                return Math.round(v);
            }
            if ("SUM".equals(ident)) {
                return sumValue;
            }
            return resolver.apply(ident);
        }

        private double number() {
            int start = pos;
            while (pos < src.length() && (Character.isDigit(src.charAt(pos)) || src.charAt(pos) == '.')) {
                pos++;
            }
            String text = src.substring(start, pos);
            try {
                return Double.parseDouble(text);
            } catch (NumberFormatException e) {
                fail("数字不合法 " + text);
                return 0;
            }
        }

        private String identifier() {
            int start = pos;
            while (pos < src.length() && (Character.isLetterOrDigit(src.charAt(pos))
                    || src.charAt(pos) == '.' || src.charAt(pos) == '_')) {
                pos++;
            }
            return src.substring(start, pos);
        }

        private boolean peek(char c) {
            return pos < src.length() && src.charAt(pos) == c;
        }

        private void expect(char c) {
            skipWs();
            if (!peek(c)) {
                fail("公式期望字符 '" + c + "'");
            }
            pos++;
        }

        private void skipWs() {
            while (pos < src.length() && Character.isWhitespace(src.charAt(pos))) {
                pos++;
            }
        }

        private void fail(String msg) {
            throw formulaInvalid(msg, src);
        }
    }
}
