package com.adscale.service;

import com.adscale.common.BusinessException;
import com.adscale.entity.Assessment;
import com.adscale.entity.ItemResponse;
import com.adscale.entity.Scale;
import com.adscale.mapper.AssessmentMapper;
import com.adscale.mapper.ItemResponseMapper;
import com.adscale.mapper.ScaleMapper;
import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.api.Assumptions.assumeTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 单表自动计分（规范 v1.8 §8）：用真实量表定义做手算对照，
 * 覆盖 sum/reverse/formula/none/rule、NA 剔除、缺项不计分、AVLT number 不计分、norms 不自动判定。
 */
class ScoringServiceTest {

    private static final String FORMULA_DEF = """
            {"scaleCode":"T-FORMULA","sections":[{"code":"s","items":[
              {"code":"T.A","type":"radio","options":[{"code":"Y","label":"是","score":1},{"code":"N","label":"否","score":0}]},
              {"code":"T.B","type":"radio","options":[{"code":"3","label":"高","score":3},{"code":"0","label":"低","score":0}]},
              {"code":"T.N","type":"number","label":"次数"}
            ]}],"scoring":{"mode":"formula","items":"*","formula":"%s"}}""";

    private ObjectMapper objectMapper;
    private ScaleMapper scaleMapper;
    private ScaleService scaleService;
    private ItemResponseMapper itemResponseMapper;
    private AssessmentMapper assessmentMapper;
    private ScoringService service;

    @BeforeAll
    static void initTableInfo() {
        TableInfoHelper.initTableInfo(new MapperBuilderAssistant(new MybatisConfiguration(), ""), Assessment.class);
    }

    @BeforeEach
    void setUp() {
        objectMapper = new ObjectMapper();
        scaleMapper = mock(ScaleMapper.class);
        scaleService = mock(ScaleService.class);
        itemResponseMapper = mock(ItemResponseMapper.class);
        assessmentMapper = mock(AssessmentMapper.class);
        service = new ScoringService(objectMapper, scaleMapper, scaleService, itemResponseMapper, assessmentMapper);
    }

    // ---------- 真实定义 × 手算 ----------

    @Test
    void gdsReverseRealDefinitionMatchesHandCalc() {
        String def = realDefinition("H7-GDS.json");

        ScoringService.Outcome allNo = service.compute(def, answerAll(def, Map.of(), ScoringServiceTest::minOption));
        assertThat(allNo.totalScore()).isEqualByComparingTo("5.00");
        assertThat(allNo.calcStatus()).isEqualTo(1);

        ScoringService.Outcome allYes = service.compute(def, answerAll(def, Map.of(), ScoringServiceTest::maxOption));
        assertThat(allYes.totalScore()).isEqualByComparingTo("10.00");
        assertThat(allYes.calcDetail()).contains("\"engine\":\"v1.8-reverse\"");

        Map<String, String> overrides = new HashMap<>();
        overrides.put("GDS.01", "Y");
        overrides.put("GDS.02", "Y");
        overrides.put("GDS.05", "Y");
        ScoringService.Outcome mixed = service.compute(def, answerAll(def, overrides, ScoringServiceTest::minOption));
        assertThat(mixed.totalScore()).isEqualByComparingTo("4.00");
        assertThat(mixed.calcDetail()).contains("GDS.01").doesNotContain("正常").doesNotContain("resultLevel");
    }

    @Test
    void mmseSumRealDefinitionMatchesHandCalc() {
        String def = realDefinition("H2-MMSE.json");

        assertThat(service.compute(def, answerAll(def, Map.of(), ScoringServiceTest::maxOption)).totalScore())
                .isEqualByComparingTo("30.00");
        assertThat(service.compute(def, answerAll(def, Map.of(), ScoringServiceTest::minOption)).totalScore())
                .isEqualByComparingTo("0.00");

        Map<String, String> firstTen = new HashMap<>();
        for (int i = 1; i <= 10; i++) {
            firstTen.put("MMSE.2." + i, "Y");
        }
        ScoringService.Outcome third = service.compute(def, answerAll(def, firstTen, ScoringServiceTest::minOption));
        assertThat(third.totalScore()).isEqualByComparingTo("10.00");
        assertThat(third.calcStatus()).isEqualTo(1);
        assertThat(third.calcDetail()).contains("\"engine\":\"v1.8-sum\"");
    }

    @Test
    void avltNumberItemsAreNotAutoCounted() {
        String def = realDefinition("H3-AVLT.json");

        List<ItemResponse> full = new ArrayList<>(answerAll(def, Map.of(), ScoringServiceTest::maxOption));
        full.add(num("AVLT.N6.C01", "99"));
        full.add(num("AVLT.N6.C02", "99"));
        full.add(num("AVLT.N6.C03", "99"));
        ScoringService.Outcome allMax = service.compute(def, full);
        assertThat(allMax.totalScore()).isEqualByComparingTo("84.00");

        ScoringService.Outcome allMin = service.compute(def, answerAll(def, Map.of(), ScoringServiceTest::minOption));
        assertThat(allMin.totalScore()).isEqualByComparingTo("0.00");

        Map<String, String> overrides = new HashMap<>();
        for (Map<String, Object> item : itemsOf(def)) {
            String code = (String) item.get("code");
            if (code.startsWith("AVLT.N2.") || code.startsWith("AVLT.N3.")
                    || code.startsWith("AVLT.N4.") || code.startsWith("AVLT.N5.")) {
                overrides.put(code, "N");
            }
        }
        ScoringService.Outcome partial = service.compute(def, answerAll(def, overrides, ScoringServiceTest::maxOption));
        assertThat(partial.totalScore()).isEqualByComparingTo("36.00");
    }

    @Test
    void edinFormulaRealDefinitionMatchesHandCalc() {
        String def = realDefinition("H1-EDIN.json");

        assertThat(service.compute(def, answerAll(def, allSet(def, "R"), ScoringServiceTest::maxOption)).totalScore())
                .isEqualByComparingTo("50.00");
        assertThat(service.compute(def, answerAll(def, allSet(def, "L"), ScoringServiceTest::maxOption)).totalScore())
                .isEqualByComparingTo("-50.00");
        assertThat(service.compute(def, answerAll(def, allSet(def, "B"), ScoringServiceTest::maxOption)).totalScore())
                .isEqualByComparingTo("0.00");

        Map<String, String> mixed = new HashMap<>();
        mixed.put("EDIN.01", "L");
        mixed.put("EDIN.02", "L");
        mixed.put("EDIN.03", "L");
        mixed.put("EDIN.04", "B");
        mixed.put("EDIN.05", "B");
        for (int i = 6; i <= 10; i++) {
            mixed.put(String.format("EDIN.%02d", i), "R");
        }
        ScoringService.Outcome outcome = service.compute(def, answerAll(def, mixed, ScoringServiceTest::maxOption));
        assertThat(outcome.totalScore()).isEqualByComparingTo("10.00");
        assertThat(outcome.calcDetail()).contains("\"engine\":\"v1.8-formula\"");
    }

    @Test
    void mesFormulaRealDefinitionSumsTenScoredItems() {
        String def = realDefinition("H8-MES.json");
        List<ItemResponse> full = List.of(
                num("MES.N1", "9"), num("MES.N2", "9"), num("MES.N3", "9"),
                num("MES.FLU", "9"), num("MES.TAP1", "9"), num("MES.TAP1.SEC", "30"),
                num("MES.REC4", "9"), num("MES.HAND.R", "9"), num("MES.HAND.L", "9"),
                num("MES.TAP2", "9"), num("MES.TAP2.SEC", "40"), num("MES.REC5", "9"));

        ScoringService.Outcome scored = service.compute(def, full);
        assertThat(scored.totalScore()).isEqualByComparingTo("90.00");
        assertThat(scored.calcStatus()).isEqualTo(1);
        assertThat(scored.calcDetail()).contains("\"engine\":\"v1.8-formula\"");

        ScoringService.Outcome missing = service.compute(def, full.stream()
                .filter(r -> !"MES.REC5".equals(r.getItemCode())).toList());
        assertThat(missing.totalScore()).isNull();
        assertThat(missing.calcStatus()).isEqualTo(0);
        assertThat(missing.calcDetail()).contains("\"status\":\"incomplete\"").contains("MES.REC5");
    }

    @Test
    void vftFormulaRealDefinitionUsesSixtySecondCount() {
        String def = realDefinition("H4-VFT.json");
        List<ItemResponse> responses = List.of(num("VFT.T15", "4"), num("VFT.T30", "8"),
                num("VFT.T45", "11"), num("VFT.T60", "15"));

        ScoringService.Outcome scored = service.compute(def, responses);
        assertThat(scored.totalScore()).isEqualByComparingTo("15.00");
        assertThat(scored.calcStatus()).isEqualTo(1);
        assertThat(scored.calcDetail()).contains("\"engine\":\"v1.8-formula\"");

        ScoringService.Outcome missing = service.compute(def, responses.stream()
                .filter(r -> !"VFT.T60".equals(r.getItemCode())).toList());
        assertThat(missing.totalScore()).isNull();
        assertThat(missing.calcStatus()).isEqualTo(0);
        assertThat(missing.calcDetail()).contains("\"status\":\"incomplete\"").contains("VFT.T60");
    }

    @Test
    void scdDScoresHalfPoints() {
        String def = realDefinition("SCD-D.json");

        assertThat(service.compute(def, answerAll(def, Map.of(), ScoringServiceTest::maxOption)).totalScore())
                .isEqualByComparingTo("9.00");

        Map<String, String> overrides = new HashMap<>();
        overrides.put("SCD.D04", "2");
        overrides.put("SCD.D05", "2");
        overrides.put("SCD.D07", "2");
        ScoringService.Outcome outcome = service.compute(def, answerAll(def, overrides, ScoringServiceTest::maxOption));
        assertThat(outcome.totalScore()).isEqualByComparingTo("7.50");
    }

    // ---------- NA / 缺项 ----------

    @Test
    void naItemsAreExcludedFromSum() {
        String def = realDefinition("H2-MMSE.json");
        List<ItemResponse> responses = new ArrayList<>();
        for (Map<String, Object> item : itemsOf(def)) {
            String code = (String) item.get("code");
            responses.add("MMSE.2.1".equals(code) ? na(code) : resp(code, "Y"));
        }

        ScoringService.Outcome outcome = service.compute(def, responses);

        assertThat(outcome.totalScore()).isEqualByComparingTo("29.00");
        assertThat(outcome.calcStatus()).isEqualTo(1);
        assertThat(outcome.calcDetail()).contains("NA 剔除").contains("MMSE.2.1");
    }

    @Test
    void missingAnswerMakesAssessmentUnscoredInsteadOfZero() {
        String def = realDefinition("H2-MMSE.json");
        List<ItemResponse> responses = new ArrayList<>();
        for (Map<String, Object> item : itemsOf(def)) {
            String code = (String) item.get("code");
            if (!"MMSE.2.30".equals(code)) {
                responses.add(resp(code, "Y"));
            }
        }

        ScoringService.Outcome outcome = service.compute(def, responses);

        assertThat(outcome.totalScore()).isNull();
        assertThat(outcome.calcStatus()).isEqualTo(0);
        assertThat(outcome.calcDetail()).contains("\"status\":\"incomplete\"").contains("MMSE.2.30");
    }

    // ---------- 模式与公式 ----------

    @Test
    void noneModeReturnsUnscored() {
        String def = """
                {"scaleCode":"SCD-A","sections":[{"code":"a","items":[
                  {"code":"SCD.A1","type":"radio","options":[{"code":"1","label":"男"},{"code":"2","label":"女"}]}
                ]}]}""";
        ScoringService.Outcome outcome = service.compute(def, List.of(resp("SCD.A1", "1")));
        assertThat(outcome.totalScore()).isNull();
        assertThat(outcome.calcStatus()).isEqualTo(0);
        assertThat(outcome.calcDetail()).contains("\"engine\":\"v1.8-none\"");
    }

    @Test
    void ruleModeIsNotAutoScoredInPhaseOne() {
        String def = """
                {"scaleCode":"CDR","sections":[{"code":"c","items":[
                  {"code":"CDR.MEM","type":"radio","options":[{"code":"0","label":"0","score":0},{"code":"1","label":"1","score":1}]}
                ]}],"scoring":{"mode":"rule","description":"CDR 总体分级"}}""";
        ScoringService.Outcome outcome = service.compute(def, List.of(resp("CDR.MEM", "1")));
        assertThat(outcome.totalScore()).isNull();
        assertThat(outcome.calcStatus()).isEqualTo(0);
        assertThat(outcome.calcDetail()).contains("\"engine\":\"v1.8-rule\"");
    }

    @Test
    void formulaSupportsSumItemRefsNumbersDivisionAndRound() {
        List<ItemResponse> responses = List.of(resp("T.A", "Y"), resp("T.B", "3"), num("T.N", "9"));

        // SUM 只覆盖可计分选项条目：T.A=1 + T.B=3 = 4，不含 number 的 9
        assertThat(service.compute(formulaDef("SUM"), responses).totalScore()).isEqualByComparingTo("4.00");
        assertThat(service.compute(formulaDef("T.A + T.B"), responses).totalScore()).isEqualByComparingTo("4.00");
        assertThat(service.compute(formulaDef("T.N * 2 + SUM"), responses).totalScore()).isEqualByComparingTo("22.00");
        assertThat(service.compute(formulaDef("round((SUM + T.N) / 2)"), responses).totalScore())
                .isEqualByComparingTo("7.00");
        assertThat(service.compute(formulaDef("(SUM) / 2"), List.of(resp("T.A", "Y"), resp("T.B", "0")))
                .totalScore()).isEqualByComparingTo("0.50");
    }

    @Test
    void formulaReferencingUnansweredNumberItemIsUnscored() {
        ScoringService.Outcome outcome = service.compute(formulaDef("SUM + T.N"),
                List.of(resp("T.A", "Y"), resp("T.B", "3")));
        assertThat(outcome.totalScore()).isNull();
        assertThat(outcome.calcStatus()).isEqualTo(0);
        assertThat(outcome.calcDetail()).contains("\"status\":\"incomplete\"").contains("T.N");
    }

    @Test
    void malformedFormulasAreRejected() {
        List<String> bad = List.of("(SUM) *", "SUM / 0", "SUM + UNKNOWN", "SUM 1", "foo(1)", "1 + @");
        for (String expr : bad) {
            assertThatThrownBy(() -> service.compute(formulaDef(expr),
                    List.of(resp("T.A", "Y"), resp("T.B", "3"))))
                    .isInstanceOf(BusinessException.class)
                    .extracting("code").isEqualTo(ScoringService.ERR_FORMULA_INVALID);
        }
    }

    @Test
    void invalidScoringDefinitionIsRejected() {
        assertDefinitionInvalid("{\"sections\":[],\"scoring\":{\"mode\":\"avg\"}}");
        assertDefinitionInvalid("{\"sections\":[{\"items\":[{\"code\":\"T.A\",\"type\":\"radio\","
                + "\"options\":[{\"code\":\"Y\",\"score\":1}]}]}],"
                + "\"scoring\":{\"mode\":\"sum\",\"items\":[\"T.NOPE\"]}}");
        assertDefinitionInvalid("{\"sections\":[{\"items\":[{\"code\":\"T.A\",\"type\":\"radio\","
                + "\"options\":[{\"code\":\"Y\",\"score\":1}]}]}],"
                + "\"scoring\":{\"mode\":\"reverse\",\"items\":[\"T.A\"],\"reverseItems\":[\"T.B\"]}}");
        assertDefinitionInvalid("{\"sections\":[{\"items\":[{\"code\":\"T.A\",\"type\":\"radio\","
                + "\"options\":[{\"code\":\"Y\",\"score\":1}]}]}],"
                + "\"scoring\":{\"mode\":\"reverse\",\"items\":\"*\"}}");
        assertDefinitionInvalid("{\"sections\":[{\"items\":[{\"code\":\"T.A\",\"type\":\"radio\","
                + "\"options\":[{\"code\":\"Y\",\"score\":1}]}]}],"
                + "\"scoring\":{\"mode\":\"formula\",\"items\":\"*\"}}");
    }

    // ---------- 提交时写回 ----------

    @Test
    @SuppressWarnings("unchecked")
    void scoreOnSubmitPersistsScoreWithoutAutoResultLevel() {
        String def = realDefinition("H7-GDS.json");
        Scale scale = new Scale();
        scale.setId("scale-gds");
        scale.setDefinition(def);
        when(scaleMapper.selectById("scale-gds")).thenReturn(scale);
        when(scaleService.internalDefinitionJson(scale)).thenReturn(def);
        when(itemResponseMapper.selectList(any()))
                .thenReturn(answerAll(def, Map.of(), ScoringServiceTest::minOption));

        Assessment a = new Assessment();
        a.setId("assessment-1");
        a.setScaleId("scale-gds");
        ScoringService.Outcome outcome = service.scoreOnSubmit(a);

        assertThat(outcome.totalScore()).isEqualByComparingTo("5.00");
        assertThat(outcome.calcStatus()).isEqualTo(1);
        ArgumentCaptor<LambdaUpdateWrapper<Assessment>> captor = ArgumentCaptor.forClass(LambdaUpdateWrapper.class);
        verify(assessmentMapper).update(isNull(), captor.capture());
        String sqlSet = captor.getValue().getSqlSet();
        assertThat(sqlSet).contains("total_score=").contains("calc_detail=").contains("calc_status=")
                .doesNotContain("result_level");
        assertThat(captor.getValue().getParamNameValuePairs().values())
                .contains(new BigDecimal("5.00"), 1, outcome.calcDetail());
    }

    @Test
    @SuppressWarnings("unchecked")
    void scoreFailureIsRecordedAsCalcStatusThreeWithoutBreakingSubmit() {
        String def = formulaDef("(SUM) *");
        Scale scale = new Scale();
        scale.setId("scale-bad");
        when(scaleMapper.selectById("scale-bad")).thenReturn(scale);
        when(scaleService.internalDefinitionJson(scale)).thenReturn(def);
        when(itemResponseMapper.selectList(any())).thenReturn(List.of(resp("T.A", "Y"), resp("T.B", "3")));

        Assessment a = new Assessment();
        a.setId("assessment-bad");
        a.setScaleId("scale-bad");
        ScoringService.Outcome outcome = service.scoreOnSubmit(a);

        assertThat(outcome.totalScore()).isNull();
        assertThat(outcome.calcStatus()).isEqualTo(3);
        assertThat(outcome.calcDetail()).contains("\"status\":\"failed\"")
                .contains(ScoringService.ERR_FORMULA_INVALID);
        ArgumentCaptor<LambdaUpdateWrapper<Assessment>> captor = ArgumentCaptor.forClass(LambdaUpdateWrapper.class);
        verify(assessmentMapper).update(isNull(), captor.capture());
        assertThat(captor.getValue().getParamNameValuePairs().values()).contains(3, outcome.calcDetail());
    }

    // ---------- 工具 ----------

    private static String realDefinition(String fileName) {
        List<Path> candidates = List.of(
                Path.of("..", "docs", "01-需求", "量表定义", fileName),
                Path.of("docs", "01-需求", "量表定义", fileName));
        for (Path path : candidates) {
            if (Files.exists(path)) {
                try {
                    return Files.readString(path, StandardCharsets.UTF_8);
                } catch (IOException e) {
                    throw new UncheckedIOException(e);
                }
            }
        }
        assumeTrue(false, "未找到真实量表定义文件：" + fileName);
        return null;
    }

    private static String formulaDef(String expr) {
        return FORMULA_DEF.formatted(expr);
    }

    private void assertDefinitionInvalid(String def) {
        assertThatThrownBy(() -> service.compute(def, List.of()))
                .isInstanceOf(BusinessException.class)
                .extracting("code").isEqualTo(ScoringService.ERR_DEFINITION_INVALID);
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> parse(String json) {
        try {
            return objectMapper.readValue(json, Map.class);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    @SuppressWarnings("unchecked")
    private List<Map<String, Object>> itemsOf(String defJson) {
        List<Map<String, Object>> out = new ArrayList<>();
        for (Map<String, Object> section : (List<Map<String, Object>>) parse(defJson).get("sections")) {
            out.addAll((List<Map<String, Object>>) section.get("items"));
        }
        return out;
    }

    private Map<String, String> allSet(String defJson, String optionCode) {
        Map<String, String> overrides = new HashMap<>();
        for (Map<String, Object> item : itemsOf(defJson)) {
            overrides.put((String) item.get("code"), optionCode);
        }
        return overrides;
    }

    private List<ItemResponse> answerAll(String defJson, Map<String, String> overrides,
                                         Function<Map<String, Object>, String> defaultPicker) {
        List<ItemResponse> out = new ArrayList<>();
        for (Map<String, Object> item : itemsOf(defJson)) {
            if (!"radio".equals(item.get("type"))) {
                continue;
            }
            String code = (String) item.get("code");
            String option = overrides.containsKey(code) ? overrides.get(code) : defaultPicker.apply(item);
            if (option != null) {
                out.add(resp(code, option));
            }
        }
        return out;
    }

    private static String maxOption(Map<String, Object> item) {
        return extremeOption(item, true);
    }

    private static String minOption(Map<String, Object> item) {
        return extremeOption(item, false);
    }

    private static String extremeOption(Map<String, Object> item, boolean max) {
        String best = null;
        double bestScore = max ? Double.NEGATIVE_INFINITY : Double.POSITIVE_INFINITY;
        Object options = item.get("options");
        if (!(options instanceof List<?> list)) {
            return null;
        }
        for (Object o : list) {
            if (!(o instanceof Map<?, ?> opt) || !(opt.get("score") instanceof Number n)) {
                continue;
            }
            double score = n.doubleValue();
            if (max ? score > bestScore : score < bestScore) {
                bestScore = score;
                best = String.valueOf(opt.get("code"));
            }
        }
        return best;
    }

    private static ItemResponse resp(String code, String optionCode) {
        ItemResponse r = new ItemResponse();
        r.setItemCode(code);
        r.setOptionCode(optionCode);
        r.setIsNa(false);
        return r;
    }

    private static ItemResponse na(String code) {
        ItemResponse r = new ItemResponse();
        r.setItemCode(code);
        r.setIsNa(true);
        return r;
    }

    private static ItemResponse num(String code, String valueJson) {
        ItemResponse r = new ItemResponse();
        r.setItemCode(code);
        r.setValue(valueJson);
        r.setIsNa(false);
        return r;
    }
}
