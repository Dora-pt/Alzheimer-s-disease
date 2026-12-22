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
 * formula 支持 SUM/COUNT/条目引用/round，COUNT 用于均值（如 ECOG），naOptions 指定 N/A 选项；
 * derived 为算分形式 C（合成派生）：变量、分项表达式、分档与求和；
 * rule 为算分形式 D（评定者分级规则）：当前实现 CDR 总体分级与 CDR-SB；
 * NA 条目剔除（REQ-SCO-07）；缺项不计分、不静默按 0；norms 仅参考不判定（REQ-SCO-06）；
 * 计分异常记 calc_status=3，不影响提交本身。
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

        Map<String, Map<String, Object>> itemByCode = indexItems(def);
        Map<String, ItemResponse> responseByItem = new LinkedHashMap<>();
        for (ItemResponse r : responses) {
            responseByItem.put(r.getItemCode(), r);
        }

        if ("rule".equals(mode)) {
            return rule(scoring, itemByCode, responseByItem);
        }
        if ("derived".equals(mode)) {
            return derived(scoring, itemByCode, responseByItem);
        }
        if (!"sum".equals(mode) && !"reverse".equals(mode) && !"formula".equals(mode)) {
            throw definitionInvalid("未知计分模式 " + mode);
        }

        Set<String> scoredOptionCodes = new LinkedHashSet<>();
        for (Map.Entry<String, Map<String, Object>> e : itemByCode.entrySet()) {
            if (hasScoredOptions(e.getValue())) {
                scoredOptionCodes.add(e.getKey());
            }
        }
        Set<String> naOptions = naOptions(scoring, mode);
        Map<String, Double> optionScores = new LinkedHashMap<>();
        Set<String> optionNa = new LinkedHashSet<>();
        Set<String> optionMissing = new LinkedHashSet<>();
        for (String code : scoredOptionCodes) {
            Map<String, Object> item = itemByCode.get(code);
            ItemResponse resp = responseByItem.get(code);
            if (resp != null && Boolean.TRUE.equals(resp.getIsNa())) {
                optionNa.add(code);
                continue;
            }
            OptionValue ov = resp == null ? OptionValue.MISSING : optionValue(item, resp, naOptions);
            if (ov.kind == OptionKind.NA) {
                optionNa.add(code);
            } else if (ov.kind == OptionKind.VALUE) {
                optionScores.put(code, ov.score);
            } else {
                optionMissing.add(code);
            }
        }
        Map<String, Double> quantityValues = new LinkedHashMap<>();
        Set<String> quantityMissing = new LinkedHashSet<>();
        for (Map.Entry<String, Map<String, Object>> e : itemByCode.entrySet()) {
            String code = e.getKey();
            String type = (String) e.getValue().get("type");
            if (scoredOptionCodes.contains(code) || (!"number".equals(type) && !"time".equals(type))) {
                continue;
            }
            ItemResponse resp = responseByItem.get(code);
            Double value = numericValue(type, resp);
            if (value == null) {
                quantityMissing.add(code);
            } else {
                quantityValues.put(code, value);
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
                    optionScores, optionNa, optionMissing, quantityValues, quantityMissing);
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
                            Map<String, Double> quantityValues, Set<String> quantityMissing) {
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
        double countValue = scopedOptionCodes.size() - na.size();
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
            String type = (String) item.get("type");
            if ("number".equals(type) || "time".equals(type)) {
                if (quantityMissing.contains(code)) {
                    throw new FormulaIncomplete(code);
                }
                return quantityValues.get(code);
            }
            throw definitionInvalid("公式引用了非数值条目 " + code);
        };
        if (expr.contains("COUNT") && countValue == 0) {
            return unscored(engine, "全部条目均为 NA，COUNT 为 0，无法计算");
        }
        double result;
        try {
            result = new FormulaEvaluator(expr, sumValue, countValue, resolver).evaluate();
        } catch (FormulaIncomplete inc) {
            return incomplete(engine, List.of(inc.code));
        }
        List<String> steps = new ArrayList<>();
        if (!na.isEmpty()) {
            steps.add("NA 剔除 " + na.size() + " 项：" + String.join("、", na));
        }
        steps.add("formula " + expr + " = " + num(result) + "（SUM=" + num(sumValue)
                + (expr.contains("COUNT") ? "，COUNT=" + num(countValue) : "") + "）");
        return scored(engine, "formula", result, steps);
    }

    // ---------- derived：算分形式 C（合成派生） ----------

    private Outcome derived(Map<String, Object> scoring, Map<String, Map<String, Object>> itemByCode,
                            Map<String, ItemResponse> responseByItem) {
        String engine = "v1.8-derived";
        Map<String, Object> derived = asMap(scoring.get("derived"));
        if (derived == null) {
            throw definitionInvalid("derived 模式缺少 derived");
        }
        Map<String, Map<String, Object>> varSpecs = new LinkedHashMap<>();
        for (Map<String, Object> spec : asMapList(derived.get("vars"))) {
            String id = requireString(spec.get("id"), "derived.vars.id");
            if (varSpecs.containsKey(id) || itemByCode.containsKey(id)) {
                throw definitionInvalid("derived 变量 id 重复：" + id);
            }
            varSpecs.put(id, spec);
        }
        List<Map<String, Object>> componentSpecs = asMapList(derived.get("components"));
        if (componentSpecs.isEmpty()) {
            throw definitionInvalid("derived.components 缺失");
        }
        String totalExpr = requireString(derived.get("total"), "derived.total");
        Set<String> naOptions = naOptions(scoring, "derived");

        DerivedContext ctx = new DerivedContext(itemByCode, responseByItem, naOptions, varSpecs);
        List<Map<String, Object>> componentOutputs = new ArrayList<>();
        List<String> steps = new ArrayList<>();
        for (Map<String, Object> spec : componentSpecs) {
            String id = requireString(spec.get("id"), "derived.components.id");
            String label = requireString(spec.get("label"), "derived.components.label");
            if (ctx.componentValues.containsKey(id) || varSpecs.containsKey(id) || itemByCode.containsKey(id)) {
                throw definitionInvalid("derived 分项 id 重复：" + id);
            }
            EvalValue value = evaluateDerivedSpec(ctx, spec, "分项 " + id);
            ctx.componentValues.put(id, value);
            if (!value.missing) {
                double number = requireNumber(value, "分项 " + id);
                Map<String, Object> item = new LinkedHashMap<>();
                item.put("id", id);
                item.put("label", label);
                item.put("value", cleanNumber(number));
                componentOutputs.add(item);
                steps.add(label + " = " + num(number));
            }
        }
        if (!ctx.missing.isEmpty()) {
            return incomplete(engine, new ArrayList<>(ctx.missing));
        }
        EvalValue totalValue = evaluateDerived(ctx, totalExpr, null);
        if (!ctx.missing.isEmpty()) {
            return incomplete(engine, new ArrayList<>(ctx.missing));
        }
        double total = requireNumber(totalValue, "derived.total");
        steps.add("总分 = " + num(total));

        BigDecimal totalScore = BigDecimal.valueOf(total).setScale(2, RoundingMode.HALF_UP);
        Map<String, Object> output = new LinkedHashMap<>();
        output.put("total", totalScore);
        output.put("components", componentOutputs);
        return scoredWithOutput(engine, "derived", totalScore, steps, output);
    }

    private final class DerivedContext {
        final Map<String, Map<String, Object>> itemByCode;
        final Map<String, ItemResponse> responseByItem;
        final Set<String> naOptions;
        final Map<String, Map<String, Object>> varSpecs;
        final Map<String, EvalValue> varCache = new LinkedHashMap<>();
        final Set<String> varEvaluating = new LinkedHashSet<>();
        final Map<String, EvalValue> componentValues = new LinkedHashMap<>();
        final Set<String> missing = new LinkedHashSet<>();

        DerivedContext(Map<String, Map<String, Object>> itemByCode, Map<String, ItemResponse> responseByItem,
                       Set<String> naOptions, Map<String, Map<String, Object>> varSpecs) {
            this.itemByCode = itemByCode;
            this.responseByItem = responseByItem;
            this.naOptions = naOptions;
            this.varSpecs = varSpecs;
        }

        EvalValue itemValue(String code) {
            Map<String, Object> item = itemByCode.get(code);
            if (item == null) {
                throw definitionInvalid("表达式引用了未知条目 " + code);
            }
            ItemResponse resp = responseByItem.get(code);
            if (hasScoredOptions(item)) {
                if (resp == null || Boolean.TRUE.equals(resp.getIsNa())) {
                    missing.add(code);
                    return EvalValue.MISSING;
                }
                OptionValue ov = optionValue(item, resp, naOptions);
                String optionCode = readOptionCode(resp);
                if (ov.kind != OptionKind.VALUE || optionCode == null) {
                    missing.add(code);
                    return EvalValue.MISSING;
                }
                return EvalValue.radio(ov.score, optionCode);
            }
            String type = (String) item.get("type");
            if ("number".equals(type) || "time".equals(type)) {
                Double value = numericValue(type, resp);
                if (value == null) {
                    missing.add(code);
                    return EvalValue.MISSING;
                }
                return EvalValue.num(value);
            }
            throw definitionInvalid("表达式引用了非数值条目 " + code);
        }

        boolean isAnswered(String code) {
            Map<String, Object> item = itemByCode.get(code);
            if (item == null) {
                throw definitionInvalid("SUM/COUNT 引用了未知条目 " + code);
            }
            ItemResponse resp = responseByItem.get(code);
            if (resp == null || Boolean.TRUE.equals(resp.getIsNa())) {
                return false;
            }
            if (hasScoredOptions(item)) {
                OptionValue ov = optionValue(item, resp, naOptions);
                return ov.kind == OptionKind.VALUE;
            }
            String type = (String) item.get("type");
            if ("number".equals(type) || "time".equals(type)) {
                return numericValue(type, resp) != null;
            }
            throw definitionInvalid("SUM/COUNT 范围内条目非数值：" + code);
        }

        EvalValue resolve(String id) {
            if (itemByCode.containsKey(id)) {
                return itemValue(id);
            }
            if (varSpecs.containsKey(id)) {
                return varValue(id);
            }
            if (componentValues.containsKey(id)) {
                return componentValues.get(id);
            }
            throw definitionInvalid("表达式引用了未知标识符 " + id);
        }

        EvalValue varValue(String id) {
            if (varCache.containsKey(id)) {
                return varCache.get(id);
            }
            if (!varEvaluating.add(id)) {
                throw definitionInvalid("derived 变量存在循环引用：" + id);
            }
            try {
                EvalValue value = evaluateDerivedSpec(this, varSpecs.get(id), "变量 " + id);
                varCache.put(id, value);
                return value;
            } finally {
                varEvaluating.remove(id);
            }
        }
    }

    private EvalValue evaluateDerivedSpec(DerivedContext ctx, Map<String, Object> spec, String label) {
        Object itemsValue = spec.get("items");
        List<String> scope = null;
        if (itemsValue != null) {
            if (!(itemsValue instanceof List<?> list) || list.isEmpty()) {
                throw definitionInvalid(label + " 的 items 必须是非空数组");
            }
            scope = new ArrayList<>();
            for (Object o : list) {
                scope.add(String.valueOf(o));
            }
        }
        Object exprValue = spec.get("expr");
        String expr;
        if (exprValue instanceof String s && !s.isBlank()) {
            expr = s;
        } else if (exprValue == null && scope != null) {
            expr = "SUM";
        } else {
            throw definitionInvalid(label + " 缺少 expr");
        }
        EvalValue value = evaluateDerived(ctx, expr, scope);
        List<Map<String, Object>> bands = asMapList(spec.get("bands"));
        if (bands.isEmpty() || value.missing) {
            return value;
        }
        double v = requireNumber(value, label);
        for (Map<String, Object> band : bands) {
            if (bandMatches(band, v)) {
                Object bandValue = band.get("value");
                if (!(bandValue instanceof Number n)) {
                    throw definitionInvalid(label + " 的 band.value 必须是数字");
                }
                return EvalValue.num(n.doubleValue());
            }
        }
        throw formulaInvalid(label + " 分档未命中（输入 " + num(v) + "）", expr);
    }

    private EvalValue evaluateDerived(DerivedContext ctx, String expr, List<String> scope) {
        DerivedEvaluator evaluator = new DerivedEvaluator(ctx, expr, scope);
        EvalValue value = evaluator.evaluate();
        if (!value.missing && value.number != null && !Double.isFinite(value.number)) {
            throw formulaInvalid("计算结果不是有限数", expr);
        }
        return value;
    }

    private static boolean bandMatches(Map<String, Object> band, double v) {
        Object min = band.get("min");
        if (min instanceof Number n && v < n.doubleValue()) {
            return false;
        }
        Object max = band.get("max");
        if (max instanceof Number n && v > n.doubleValue()) {
            return false;
        }
        Object gt = band.get("gt");
        if (gt instanceof Number n && v <= n.doubleValue()) {
            return false;
        }
        Object lt = band.get("lt");
        if (lt instanceof Number n && v >= n.doubleValue()) {
            return false;
        }
        return true;
    }

    private static final class EvalValue {
        static final EvalValue MISSING = new EvalValue(true, null, null);

        final boolean missing;
        final Double number;
        final String text;

        private EvalValue(boolean missing, Double number, String text) {
            this.missing = missing;
            this.number = number;
            this.text = text;
        }

        static EvalValue num(double value) {
            return new EvalValue(false, value, null);
        }

        static EvalValue radio(double score, String optionCode) {
            return new EvalValue(false, score, optionCode);
        }

        static EvalValue str(String value) {
            return new EvalValue(false, null, value);
        }

        boolean truthy() {
            if (number != null) {
                return number != 0;
            }
            return text != null && !text.isEmpty();
        }
    }

    private interface ExprNode {
        EvalValue eval();
    }

    /** derived 表达式求值：优先级 或 → 与 → 比较 → 加减 → 乘除 → 一元 → 原子；if 惰性求值。 */
    private final class DerivedEvaluator {
        private final DerivedContext ctx;
        private final String src;
        private final List<String> scope;
        private int pos;

        DerivedEvaluator(DerivedContext ctx, String src, List<String> scope) {
            this.ctx = ctx;
            this.src = src;
            this.scope = scope;
        }

        EvalValue evaluate() {
            ExprNode node = parseOr();
            skipWs();
            if (pos != src.length()) {
                fail("表达式有多余内容");
            }
            return node.eval();
        }

        private ExprNode parseOr() {
            ExprNode left = parseAnd();
            while (match("||")) {
                ExprNode l = left;
                ExprNode r = parseAnd();
                left = () -> {
                    EvalValue a = l.eval();
                    if (a.missing) {
                        return EvalValue.MISSING;
                    }
                    if (a.truthy()) {
                        return EvalValue.num(1);
                    }
                    EvalValue b = r.eval();
                    if (b.missing) {
                        return EvalValue.MISSING;
                    }
                    return EvalValue.num(b.truthy() ? 1 : 0);
                };
            }
            return left;
        }

        private ExprNode parseAnd() {
            ExprNode left = parseComparison();
            while (match("&&")) {
                ExprNode l = left;
                ExprNode r = parseComparison();
                left = () -> {
                    EvalValue a = l.eval();
                    if (a.missing) {
                        return EvalValue.MISSING;
                    }
                    if (!a.truthy()) {
                        return EvalValue.num(0);
                    }
                    EvalValue b = r.eval();
                    if (b.missing) {
                        return EvalValue.MISSING;
                    }
                    return EvalValue.num(b.truthy() ? 1 : 0);
                };
            }
            return left;
        }

        private ExprNode parseComparison() {
            ExprNode left = parseAdd();
            for (String op : new String[]{"==", "!=", "<=", ">=", "<", ">"}) {
                if (match(op)) {
                    ExprNode l = left;
                    ExprNode r = parseAdd();
                    return () -> compare(l.eval(), r.eval(), op);
                }
            }
            return left;
        }

        private ExprNode parseAdd() {
            ExprNode left = parseMul();
            while (true) {
                skipWs();
                if (peek('+')) {
                    pos++;
                    ExprNode l = left;
                    ExprNode r = parseMul();
                    left = () -> arithmetic(l.eval(), r.eval(), '+');
                } else if (peek('-')) {
                    pos++;
                    ExprNode l = left;
                    ExprNode r = parseMul();
                    left = () -> arithmetic(l.eval(), r.eval(), '-');
                } else {
                    break;
                }
            }
            return left;
        }

        private ExprNode parseMul() {
            ExprNode left = parseUnary();
            while (true) {
                skipWs();
                if (peek('*')) {
                    pos++;
                    ExprNode l = left;
                    ExprNode r = parseUnary();
                    left = () -> arithmetic(l.eval(), r.eval(), '*');
                } else if (peek('/')) {
                    pos++;
                    ExprNode l = left;
                    ExprNode r = parseUnary();
                    left = () -> arithmetic(l.eval(), r.eval(), '/');
                } else {
                    break;
                }
            }
            return left;
        }

        private ExprNode parseUnary() {
            skipWs();
            if (peek('-')) {
                pos++;
                ExprNode inner = parseUnary();
                return () -> {
                    EvalValue v = inner.eval();
                    if (v.missing) {
                        return EvalValue.MISSING;
                    }
                    return EvalValue.num(-requireNumber(v, "一元负号"));
                };
            }
            if (peek('+')) {
                pos++;
                return parseUnary();
            }
            return parsePrimary();
        }

        private ExprNode parsePrimary() {
            skipWs();
            if (pos >= src.length()) {
                fail("表达式不完整");
            }
            char c = src.charAt(pos);
            if (c == '(') {
                pos++;
                ExprNode inner = parseOr();
                skipWs();
                expect(')');
                return inner;
            }
            if (c == '\'' || c == '"') {
                String text = stringLiteral(c);
                return () -> EvalValue.str(text);
            }
            if (Character.isDigit(c) || c == '.') {
                double value = number();
                return () -> EvalValue.num(value);
            }
            if (Character.isLetter(c) || c == '_') {
                String ident = identifier();
                skipWs();
                if (peek('(')) {
                    pos++;
                    if ("round".equals(ident)) {
                        ExprNode arg = parseOr();
                        skipWs();
                        expect(')');
                        return () -> {
                            EvalValue v = arg.eval();
                            if (v.missing) {
                                return EvalValue.MISSING;
                            }
                            return EvalValue.num(Math.round(requireNumber(v, "round")));
                        };
                    }
                    if ("if".equals(ident)) {
                        ExprNode cond = parseOr();
                        skipWs();
                        expect(',');
                        ExprNode yes = parseOr();
                        skipWs();
                        expect(',');
                        ExprNode no = parseOr();
                        skipWs();
                        expect(')');
                        return () -> {
                            EvalValue cv = cond.eval();
                            if (cv.missing) {
                                return EvalValue.MISSING;
                            }
                            return cv.truthy() ? yes.eval() : no.eval();
                        };
                    }
                    fail("未知函数 " + ident);
                }
                if ("SUM".equals(ident)) {
                    return this::scopeSum;
                }
                if ("COUNT".equals(ident)) {
                    return this::scopeCount;
                }
                if ("true".equals(ident)) {
                    return () -> EvalValue.num(1);
                }
                if ("false".equals(ident)) {
                    return () -> EvalValue.num(0);
                }
                return () -> ctx.resolve(ident);
            }
            fail("无法识别的字符 '" + c + "'");
            return () -> EvalValue.MISSING;
        }

        private EvalValue scopeSum() {
            if (scope == null) {
                fail("SUM 需要配合 items 使用");
            }
            double total = 0;
            boolean anyMissing = false;
            for (String code : scope) {
                EvalValue v = ctx.itemValue(code);
                if (v.missing) {
                    anyMissing = true;
                    continue;
                }
                total += requireNumber(v, "SUM");
            }
            return anyMissing ? EvalValue.MISSING : EvalValue.num(total);
        }

        private EvalValue scopeCount() {
            if (scope == null) {
                fail("COUNT 需要配合 items 使用");
            }
            int count = 0;
            for (String code : scope) {
                if (ctx.isAnswered(code)) {
                    count++;
                }
            }
            return EvalValue.num(count);
        }

        private EvalValue arithmetic(EvalValue a, EvalValue b, char op) {
            if (a.missing || b.missing) {
                return EvalValue.MISSING;
            }
            double x = requireNumber(a, "算术运算");
            double y = requireNumber(b, "算术运算");
            return switch (op) {
                case '+' -> EvalValue.num(x + y);
                case '-' -> EvalValue.num(x - y);
                case '*' -> EvalValue.num(x * y);
                case '/' -> {
                    if (y == 0) {
                        fail("除数为 0");
                    }
                    yield EvalValue.num(x / y);
                }
                default -> throw formulaInvalid("未知运算符 " + op, src);
            };
        }

        private EvalValue compare(EvalValue a, EvalValue b, String op) {
            if (a.missing || b.missing) {
                return EvalValue.MISSING;
            }
            if (a.text != null && b.text != null && (a.number == null || b.number == null)) {
                int cmp = a.text.compareTo(b.text);
                return EvalValue.num(switch (op) {
                    case "==" -> cmp == 0 ? 1 : 0;
                    case "!=" -> cmp != 0 ? 1 : 0;
                    case "<" -> cmp < 0 ? 1 : 0;
                    case "<=" -> cmp <= 0 ? 1 : 0;
                    case ">" -> cmp > 0 ? 1 : 0;
                    case ">=" -> cmp >= 0 ? 1 : 0;
                    default -> 0;
                });
            }
            if (a.number == null || b.number == null) {
                fail("比较运算类型不一致");
            }
            double x = a.number;
            double y = b.number;
            return EvalValue.num(switch (op) {
                case "==" -> x == y ? 1 : 0;
                case "!=" -> x != y ? 1 : 0;
                case "<" -> x < y ? 1 : 0;
                case "<=" -> x <= y ? 1 : 0;
                case ">" -> x > y ? 1 : 0;
                case ">=" -> x >= y ? 1 : 0;
                default -> 0;
            });
        }

        private boolean match(String token) {
            skipWs();
            if (src.startsWith(token, pos)) {
                pos += token.length();
                return true;
            }
            return false;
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

        private String stringLiteral(char quote) {
            pos++;
            StringBuilder sb = new StringBuilder();
            while (pos < src.length()) {
                char ch = src.charAt(pos++);
                if (ch == '\\' && pos < src.length()) {
                    sb.append(src.charAt(pos++));
                } else if (ch == quote) {
                    return sb.toString();
                } else {
                    sb.append(ch);
                }
            }
            fail("字符串字面量未闭合");
            return "";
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
                fail("表达式期望字符 '" + c + "'");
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

    // ---------- rule：算分形式 D（CDR 分级规则） ----------

    private Outcome rule(Map<String, Object> scoring, Map<String, Map<String, Object>> itemByCode,
                         Map<String, ItemResponse> responseByItem) {
        String engine = "v1.8-rule";
        Map<String, Object> rule = asMap(scoring.get("rule"));
        if (rule == null) {
            throw definitionInvalid("rule 模式缺少 rule");
        }
        if (!"cdr".equals(rule.get("type"))) {
            throw definitionInvalid("rule.type 目前只支持 cdr");
        }
        List<Map<String, Object>> domainSpecs = asMapList(rule.get("domains"));
        if (domainSpecs.size() != 6) {
            throw definitionInvalid("cdr 规则必须提供 6 个功能域");
        }
        String mainId = requireString(rule.get("main"), "rule.main");

        Map<String, Double> scores = new LinkedHashMap<>();
        Set<String> domainIds = new LinkedHashSet<>();
        Set<String> missing = new LinkedHashSet<>();
        for (Map<String, Object> spec : domainSpecs) {
            String id = requireString(spec.get("id"), "rule.domains.id");
            String itemCode = requireString(spec.get("item"), "rule.domains.item");
            if (!domainIds.add(id)) {
                throw definitionInvalid("功能域 id 重复：" + id);
            }
            Map<String, Object> item = itemByCode.get(itemCode);
            if (item == null) {
                throw definitionInvalid("功能域引用了未知条目 " + itemCode);
            }
            if (!hasScoredOptions(item)) {
                throw definitionInvalid("功能域条目必须是带分值的单选题 " + itemCode);
            }
            ItemResponse resp = responseByItem.get(itemCode);
            if (resp == null || Boolean.TRUE.equals(resp.getIsNa())) {
                missing.add(itemCode);
                continue;
            }
            OptionValue ov = optionValue(item, resp, Set.of());
            if (ov.kind != OptionKind.VALUE) {
                missing.add(itemCode);
                continue;
            }
            double score = ov.score;
            if (score == 9.0) {
                missing.add(itemCode);
                continue;
            }
            if (score != 0 && score != 0.5 && score != 1 && score != 2 && score != 3) {
                throw definitionInvalid("功能域分值仅支持 0/0.5/1/2/3：" + itemCode);
            }
            scores.put(id, score);
        }
        if (!domainIds.contains(mainId)) {
            throw definitionInvalid("rule.main 引用了未知功能域 " + mainId);
        }
        if (!missing.isEmpty()) {
            return incomplete(engine, new ArrayList<>(missing));
        }

        double m = scores.get(mainId);
        List<Double> secondary = new ArrayList<>();
        for (String id : domainIds) {
            if (!id.equals(mainId)) {
                secondary.add(scores.get(id));
            }
        }
        double global = cdrGlobal(m, secondary);
        double sb = 0;
        for (String id : domainIds) {
            sb += scores.get(id);
        }

        BigDecimal totalScore = BigDecimal.valueOf(global).setScale(2, RoundingMode.HALF_UP);
        List<String> steps = new ArrayList<>();
        steps.add("主域 " + mainId + "=" + num(m) + "；次要域=" + secondary.stream().map(ScoringService::num).toList());
        steps.add("CDR 总体分级=" + num(global) + "；CDR-SB=" + num(sb));

        Map<String, Object> output = new LinkedHashMap<>();
        output.put("total", totalScore);
        output.put("global", cleanNumber(global));
        output.put("sb", cleanNumber(sb));
        Map<String, Object> domains = new LinkedHashMap<>();
        for (String id : domainIds) {
            domains.put(id, cleanNumber(scores.get(id)));
        }
        output.put("domains", domains);
        return scoredWithOutput(engine, "rule", totalScore, steps, output);
    }

    /** CDR 总体分级（Morris 1993 / Knight ADRC 规则，分值以 0/0.5/1/2/3 计）。 */
    private static double cdrGlobal(double m, List<Double> secondary) {
        if (m == 0) {
            long impaired = secondary.stream().filter(s -> s >= 0.5).count();
            return impaired >= 2 ? 0.5 : 0;
        }
        if (m == 0.5) {
            long severe = secondary.stream().filter(s -> s >= 1).count();
            return severe >= 3 ? 1 : 0.5;
        }
        long equal = secondary.stream().filter(s -> s == m).count();
        long above = secondary.stream().filter(s -> s > m).count();
        long below = secondary.stream().filter(s -> s < m).count();
        if (equal >= 3) {
            return m;
        }
        if (equal >= 1 && above <= 2 && below <= 2) {
            return m;
        }
        if (equal == 0 && ((above == 3 && below == 2) || (above == 2 && below == 3))) {
            return m;
        }
        boolean useAbove = above > below;
        List<Double> side = secondary.stream().filter(s -> useAbove ? s > m : s < m).toList();
        double chosen = majorityScore(side, m);
        if (chosen == 0) {
            return 0.5;
        }
        return chosen;
    }

    private static double majorityScore(List<Double> values, double m) {
        Map<Double, Long> counts = new LinkedHashMap<>();
        for (double v : values) {
            counts.merge(v, 1L, Long::sum);
        }
        long max = counts.values().stream().mapToLong(Long::longValue).max().orElse(0);
        double best = 0;
        double bestDistance = Double.MAX_VALUE;
        for (Map.Entry<Double, Long> e : counts.entrySet()) {
            if (e.getValue() != max) {
                continue;
            }
            double distance = Math.abs(e.getKey() - m);
            if (distance < bestDistance || (distance == bestDistance && e.getKey() > best)) {
                best = e.getKey();
                bestDistance = distance;
            }
        }
        return best;
    }

    // ---------- 输出装配 ----------

    private Outcome scored(String engine, String mode, double total, List<String> steps) {
        BigDecimal totalScore = BigDecimal.valueOf(total).setScale(2, RoundingMode.HALF_UP);
        Map<String, Object> output = new LinkedHashMap<>();
        output.put("total", totalScore);
        return scoredWithOutput(engine, mode, totalScore, steps, output);
    }

    private Outcome scoredWithOutput(String engine, String mode, BigDecimal totalScore, List<String> steps,
                                     Map<String, Object> output) {
        Map<String, Object> detail = new LinkedHashMap<>();
        detail.put("engine", engine);
        detail.put("mode", mode);
        detail.put("steps", steps);
        detail.put("output", output);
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

    private enum OptionKind { VALUE, NA, MISSING }

    private static final class OptionValue {
        static final OptionValue MISSING = new OptionValue(OptionKind.MISSING, 0);
        static final OptionValue NA = new OptionValue(OptionKind.NA, 0);

        final OptionKind kind;
        final double score;

        private OptionValue(OptionKind kind, double score) {
            this.kind = kind;
            this.score = score;
        }

        static OptionValue value(double score) {
            return new OptionValue(OptionKind.VALUE, score);
        }
    }

    private OptionValue optionValue(Map<String, Object> item, ItemResponse resp, Set<String> naOptions) {
        String optionCode = readOptionCode(resp);
        if (optionCode == null) {
            return OptionValue.MISSING;
        }
        if (naOptions.contains(optionCode)) {
            return OptionValue.NA;
        }
        for (Map<String, Object> opt : asMapList(item.get("options"))) {
            if (optionCode.equals(String.valueOf(opt.get("code")))) {
                return opt.get("score") instanceof Number n
                        ? OptionValue.value(n.doubleValue())
                        : OptionValue.MISSING;
            }
        }
        return OptionValue.MISSING;
    }

    @SneakyThrows
    private String readOptionCode(ItemResponse resp) {
        String optionCode = resp.getOptionCode();
        if ((optionCode == null || optionCode.isBlank()) && resp.getValue() != null) {
            Object parsed = objectMapper.readValue(resp.getValue(), Object.class);
            if (parsed instanceof String s) {
                optionCode = s;
            }
        }
        return optionCode == null || optionCode.isBlank() ? null : optionCode;
    }

    private Double numericValue(String type, ItemResponse resp) {
        if (resp == null || Boolean.TRUE.equals(resp.getIsNa()) || resp.getValue() == null) {
            return null;
        }
        return "time".equals(type) ? timeValue(resp) : numberValue(resp);
    }

    @SneakyThrows
    private Double numberValue(ItemResponse resp) {
        if (resp.getValue() == null) {
            return null;
        }
        Object parsed = objectMapper.readValue(resp.getValue(), Object.class);
        return parsed instanceof Number n ? n.doubleValue() : null;
    }

    @SneakyThrows
    private Double timeValue(ItemResponse resp) {
        if (resp.getValue() == null) {
            return null;
        }
        Object parsed = objectMapper.readValue(resp.getValue(), Object.class);
        if (parsed instanceof Number n) {
            return n.doubleValue();
        }
        if (!(parsed instanceof String s)) {
            return null;
        }
        String[] parts = s.trim().split(":");
        if (parts.length < 2 || parts.length > 3) {
            return null;
        }
        try {
            int hour = Integer.parseInt(parts[0].trim());
            int minute = Integer.parseInt(parts[1].trim());
            int second = parts.length == 3 ? Integer.parseInt(parts[2].trim()) : 0;
            if (hour < 0 || hour > 24 || minute < 0 || minute > 59 || second < 0 || second > 59) {
                return null;
            }
            return hour + minute / 60.0 + second / 3600.0;
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private Set<String> naOptions(Map<String, Object> scoring, String mode) {
        Object raw = scoring.get("naOptions");
        if (raw == null) {
            return Set.of();
        }
        if (!"formula".equals(mode) && !"derived".equals(mode)) {
            throw definitionInvalid("naOptions 仅可用于 formula/derived 模式");
        }
        if (!(raw instanceof List<?> list) || list.isEmpty()) {
            throw definitionInvalid("naOptions 必须是非空数组");
        }
        LinkedHashSet<String> out = new LinkedHashSet<>();
        for (Object o : list) {
            if (!(o instanceof String s) || s.isBlank()) {
                throw definitionInvalid("naOptions 只能包含非空字符串");
            }
            out.add(s);
        }
        return out;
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

    private static String requireString(Object value, String field) {
        if (!(value instanceof String s) || s.isBlank()) {
            throw definitionInvalid(field + " 缺失");
        }
        return s;
    }

    private static double requireNumber(EvalValue value, String label) {
        if (value.missing || value.number == null) {
            throw definitionInvalid(label + " 需要数值结果");
        }
        return value.number;
    }

    private static BigDecimal cleanNumber(double v) {
        BigDecimal bd = BigDecimal.valueOf(v).setScale(4, RoundingMode.HALF_UP).stripTrailingZeros();
        return bd.scale() < 0 ? bd.setScale(0, RoundingMode.UNNECESSARY) : bd;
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
     * 公式求值：支持 SUM、COUNT、条目码引用、数字、+ - * / ( )、round()。
     */
    private static final class FormulaEvaluator {

        private final String src;
        private final double sumValue;
        private final double countValue;
        private final Function<String, Double> resolver;
        private int pos;

        FormulaEvaluator(String src, double sumValue, double countValue, Function<String, Double> resolver) {
            this.src = src;
            this.sumValue = sumValue;
            this.countValue = countValue;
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
            if ("COUNT".equals(ident)) {
                return countValue;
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
