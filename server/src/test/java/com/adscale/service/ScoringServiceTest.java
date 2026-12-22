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

    // ---------- 二期：ECOG 均值（COUNT + naOptions） ----------

    @Test
    void ecogFormulaRealDefinitionAveragesFinishedItemsExcludingNa() {
        String def = realDefinition("H11-ECOG.json");

        Map<String, String> allOne = new HashMap<>();
        Map<String, String> allFour = new HashMap<>();
        Map<String, String> allTwo = new HashMap<>();
        for (int i = 1; i <= 12; i++) {
            String code = String.format("ECOG.%02d", i);
            allOne.put(code, "1");
            allTwo.put(code, "2");
            allFour.put(code, "4");
        }
        ScoringService.Outcome min = service.compute(def, answerAll(def, allOne, ScoringServiceTest::minOption));
        assertThat(min.totalScore()).isEqualByComparingTo("1.00");
        assertThat(min.calcDetail()).contains("\"engine\":\"v1.8-formula\"").contains("COUNT=12");
        assertThat(service.compute(def, answerAll(def, allFour, ScoringServiceTest::minOption)).totalScore())
                .isEqualByComparingTo("4.00");

        List<ItemResponse> withNa = new ArrayList<>();
        for (ItemResponse r : answerAll(def, allTwo, ScoringServiceTest::minOption)) {
            if ("ECOG.01".equals(r.getItemCode()) || "ECOG.02".equals(r.getItemCode())) {
                withNa.add(na(r.getItemCode()));
            } else {
                withNa.add(r);
            }
        }
        ScoringService.Outcome averaged = service.compute(def, withNa);
        assertThat(averaged.totalScore()).isEqualByComparingTo("2.00");
        assertThat(averaged.calcDetail()).contains("NA 剔除 2 项").contains("COUNT=10");

        List<ItemResponse> allNa = new ArrayList<>();
        for (int i = 1; i <= 12; i++) {
            allNa.add(na(String.format("ECOG.%02d", i)));
        }
        ScoringService.Outcome none = service.compute(def, allNa);
        assertThat(none.totalScore()).isNull();
        assertThat(none.calcStatus()).isEqualTo(0);
        assertThat(none.calcDetail()).contains("COUNT 为 0");
    }

    // ---------- 二期：合成派生（PSQI / MOCA / BNT / NPI / ADAS） ----------

    @Test
    void psqiDerivedRealDefinitionMatchesPaperRules() {
        String def = realDefinition("H12-PSQI.json");

        // 质量 1 + 入睡(1+0→1) + 时长 7h→1 + 效率 7/8→0 + 障碍 0 + 药物 0 + 日间 2→1 = 4
        List<ItemResponse> standard = psqi("23:00", "20", "07:00", "7", "1", "1", "2", "1", "2", "2");
        ScoringService.Outcome outcome = service.compute(def, standard);
        assertThat(outcome.totalScore()).isEqualByComparingTo("4.00");
        assertThat(outcome.calcStatus()).isEqualTo(1);
        assertThat(outcome.calcDetail()).contains("\"engine\":\"v1.8-derived\"")
                .contains("睡眠质量 = 1").contains("入睡时间 = 1").contains("睡眠时间 = 1")
                .contains("睡眠效率 = 0").contains("日间功能障碍 = 1").contains("总分 = 4");

        // 全 1：时长 0h→3、效率 0%→3，其余为 0 = 6
        List<ItemResponse> lowest = psqi("23:00", "0", "07:00", "0", "1", "1", "1", "1", "1", "1");
        assertThat(service.compute(def, lowest).totalScore()).isEqualByComparingTo("6.00");

        // 跨午夜：23:00 上床、01:00 起床 = 在床 2h，睡 2h → 效率 100%→0，时长 2h→3 = 3
        List<ItemResponse> midnight = psqi("23:00", "0", "01:00", "2", "1", "1", "1", "1", "1", "1");
        ScoringService.Outcome crossed = service.compute(def, midnight);
        assertThat(crossed.totalScore()).isEqualByComparingTo("3.00");
        assertThat(crossed.calcDetail()).contains("睡眠效率 = 0").contains("睡眠时间 = 3");

        ScoringService.Outcome missing = service.compute(def, standard.stream()
                .filter(r -> !"PSQI.04".equals(r.getItemCode())).toList());
        assertThat(missing.totalScore()).isNull();
        assertThat(missing.calcStatus()).isEqualTo(0);
        assertThat(missing.calcDetail()).contains("\"status\":\"incomplete\"").contains("PSQI.04");
    }

    @Test
    void mocaDerivedRealDefinitionMatchesHandCalc() {
        String def = realDefinition("H15-MOCA.json");

        ScoringService.Outcome max = service.compute(def,
                moca("1", "13", "1", "3", "1", "1", "9", "1", "1", "2"));
        assertThat(max.totalScore()).isEqualByComparingTo("30.00");
        assertThat(max.calcDetail()).contains("\"engine\":\"v1.8-derived\"").contains("总分 = 30");

        ScoringService.Outcome min = service.compute(def,
                moca("0", "0", "0", "0", "0", "0", "0", "0", "3", "5"));
        assertThat(min.totalScore()).isEqualByComparingTo("0.00");

        List<ItemResponse> partial = new ArrayList<>();
        partial.add(resp("MOCA.EXEC.1", "1"));
        partial.add(num("MOCA.VF.N", "8"));
        for (int i = 1; i <= 6; i++) partial.add(resp("MOCA.OR." + i, i <= 3 ? "1" : "0"));
        partial.add(num("MOCA.CALC.N", "2"));
        for (int i = 1; i <= 3; i++) partial.add(resp("MOCA.ABS." + i, i == 1 ? "1" : "0"));
        for (int i = 1; i <= 5; i++) partial.add(resp(String.format("MOCA.DR.%02d", i), i <= 2 ? "1" : "0"));
        partial.add(num("MOCA.VS.N", "5"));
        for (int i = 1; i <= 4; i++) partial.add(resp("MOCA.NAM." + i, i <= 3 ? "1" : "0"));
        partial.add(num("MOCA.ATT.1", "2"));
        partial.add(num("MOCA.ATT.2", "3"));
        ScoringService.Outcome mixed = service.compute(def, partial);
        assertThat(mixed.totalScore()).isEqualByComparingTo("15.00");
        assertThat(mixed.calcDetail()).contains("流畅性 = 1").contains("视知觉 = 1").contains("注意 = 1");

        List<ItemResponse> missingVs = moca("1", "13", "1", "3", "1", "1", "9", "1", "1", "2")
                .stream().filter(r -> !"MOCA.VS.N".equals(r.getItemCode())).toList();
        ScoringService.Outcome incomplete = service.compute(def, missingVs);
        assertThat(incomplete.totalScore()).isNull();
        assertThat(incomplete.calcDetail()).contains("\"status\":\"incomplete\"").contains("MOCA.VS.N");
    }

    @Test
    void bntDerivedRealDefinitionCountsSpontaneousOrCuedNaming() {
        String def = realDefinition("H5-BNT.json");

        List<ItemResponse> direct = new ArrayList<>();
        for (Map<String, Object> item : itemsOf(def)) {
            String code = (String) item.get("code");
            if (code.endsWith(".NAM")) {
                direct.add(resp(code, "Y"));
            }
        }
        ScoringService.Outcome allDirect = service.compute(def, direct);
        assertThat(allDirect.totalScore()).isEqualByComparingTo("30.00");
        assertThat(allDirect.calcDetail()).contains("\"engine\":\"v1.8-derived\"");

        List<ItemResponse> mixed = new ArrayList<>();
        for (ItemResponse r : direct) {
            if ("BNT.02.NAM".equals(r.getItemCode()) || "BNT.03.NAM".equals(r.getItemCode())) {
                mixed.add(resp(r.getItemCode(), "N"));
            } else {
                mixed.add(r);
            }
        }
        mixed.add(resp("BNT.02.CUE", "Y"));
        mixed.add(resp("BNT.03.CUE", "N"));
        assertThat(service.compute(def, mixed).totalScore()).isEqualByComparingTo("29.00");

        List<ItemResponse> missingCue = mixed.stream()
                .filter(r -> !"BNT.02.CUE".equals(r.getItemCode())).toList();
        ScoringService.Outcome incomplete = service.compute(def, missingCue);
        assertThat(incomplete.totalScore()).isNull();
        assertThat(incomplete.calcStatus()).isEqualTo(0);
        assertThat(incomplete.calcDetail()).contains("\"status\":\"incomplete\"").contains("BNT.02.CUE");
    }

    @Test
    void npiDerivedRealDefinitionSumsFrequencyTimesSeverity() {
        String def = realDefinition("H10-NPI.json");

        List<ItemResponse> all = new ArrayList<>();
        for (int i = 1; i <= 12; i++) {
            String prefix = String.format("NPI.%02d.", i);
            all.add(resp(prefix + "A", "1"));
            all.add(resp(prefix + "B", "3"));
            all.add(resp(prefix + "C", "2"));
            all.add(resp(prefix + "D", "5"));
        }
        ScoringService.Outcome full = service.compute(def, all);
        assertThat(full.totalScore()).isEqualByComparingTo("72.00");
        assertThat(full.calcDetail()).contains("\"engine\":\"v1.8-derived\"").contains("总分 = 72")
                .contains("照料者痛苦度合计 = 60");

        List<ItemResponse> oneAbsent = new ArrayList<>();
        for (ItemResponse r : all) {
            if (r.getItemCode().startsWith("NPI.03.")) {
                continue;
            }
            oneAbsent.add(r);
        }
        oneAbsent.add(resp("NPI.03.A", "0"));
        ScoringService.Outcome absent = service.compute(def, oneAbsent);
        assertThat(absent.totalScore()).isEqualByComparingTo("66.00");
        assertThat(absent.calcDetail()).contains("照料者痛苦度合计 = 55");

        List<ItemResponse> missingSeverity = all.stream()
                .filter(r -> !"NPI.05.C".equals(r.getItemCode())).toList();
        ScoringService.Outcome incomplete = service.compute(def, missingSeverity);
        assertThat(incomplete.totalScore()).isNull();
        assertThat(incomplete.calcStatus()).isEqualTo(0);
        assertThat(incomplete.calcDetail()).contains("\"status\":\"incomplete\"").contains("NPI.05.C");
    }

    @Test
    void adasDerivedRealDefinitionMatchesHandCalc() {
        String def = realDefinition("ADAS.json");

        ScoringService.Outcome best = service.compute(def, answerAll(def, Map.of(), ScoringServiceTest::minOption));
        assertThat(best.totalScore()).isEqualByComparingTo("0.00");
        assertThat(best.calcDetail()).contains("\"engine\":\"v1.8-derived\"").contains("总分 = 0");

        ScoringService.Outcome worst = service.compute(def, answerAll(def, Map.of(), ScoringServiceTest::maxOption));
        assertThat(worst.totalScore()).isEqualByComparingTo("75.00");
        assertThat(worst.calcDetail()).contains("单词回忆 = 10").contains("命名 = 5")
                .contains("结构性练习 = 5").contains("单词辨认 = 12").contains("注意力 = 5");

        Map<String, String> partial = new HashMap<>();
        partial.put("ADAS.Q2.I01", "N");
        partial.put("ADAS.Q2.I02", "N");
        partial.put("ADAS.Q2.I03", "N");
        partial.put("ADAS.Q4.F01", "N");
        partial.put("ADAS.Q8", "3");
        ScoringService.Outcome mixed = service.compute(def, answerAll(def, partial, ScoringServiceTest::minOption));
        assertThat(mixed.totalScore()).isEqualByComparingTo("5.00");
        assertThat(mixed.calcDetail()).contains("命名 = 1").contains("结构性练习 = 1")
                .contains("回忆测验指令 = 3");

        List<ItemResponse> missingRecall = answerAll(def, Map.of(), ScoringServiceTest::minOption).stream()
                .filter(r -> !"ADAS.Q1.T01.W01".equals(r.getItemCode())).toList();
        ScoringService.Outcome incomplete = service.compute(def, missingRecall);
        assertThat(incomplete.totalScore()).isNull();
        assertThat(incomplete.calcDetail()).contains("\"status\":\"incomplete\"").contains("ADAS.Q1.T01.W01");
    }

    // ---------- 二期：分级规则（CDR） ----------

    @Test
    void cdrRuleRealDefinitionDerivesGlobalAndSb() {
        String def = realDefinition("CDR.json");

        ScoringService.Outcome allMild = service.compute(def, cdr("1", "1", "1", "1", "1", "1"));
        assertThat(allMild.totalScore()).isEqualByComparingTo("1.00");
        assertThat(allMild.calcDetail()).contains("\"engine\":\"v1.8-rule\"").contains("CDR 总体分级")
                .contains("\"global\":1").contains("\"sb\":6");

        ScoringService.Outcome memoryZero = service.compute(def, cdr("0", "1", "1", "0", "0", "0"));
        assertThat(memoryZero.totalScore()).isEqualByComparingTo("0.50");
        assertThat(memoryZero.calcDetail()).contains("\"global\":0.5").contains("\"sb\":2");

        ScoringService.Outcome memoryOneAllAbove = service.compute(def, cdr("1", "3", "3", "3", "3", "3"));
        assertThat(memoryOneAllAbove.totalScore()).isEqualByComparingTo("3.00");
        assertThat(memoryOneAllAbove.calcDetail()).contains("\"global\":3").contains("\"sb\":16");

        ScoringService.Outcome threeEqual = service.compute(def, cdr("1", "1", "1", "1", "0", "0"));
        assertThat(threeEqual.totalScore()).isEqualByComparingTo("1.00");
        assertThat(threeEqual.calcDetail()).contains("\"sb\":4");

        ScoringService.Outcome questionable = service.compute(def, cdr("0.5", "0", "0", "0", "0", "0"));
        assertThat(questionable.totalScore()).isEqualByComparingTo("0.50");
        assertThat(questionable.calcDetail()).contains("\"global\":0.5").contains("\"sb\":0.5");

        ScoringService.Outcome healthy = service.compute(def, cdr("0", "0", "0", "0", "0", "0"));
        assertThat(healthy.totalScore()).isEqualByComparingTo("0.00");
        assertThat(healthy.calcDetail()).contains("\"global\":0").contains("\"sb\":0");

        ScoringService.Outcome unknownDomain = service.compute(def, cdr("9", "0", "0", "0", "0", "0"));
        assertThat(unknownDomain.totalScore()).isNull();
        assertThat(unknownDomain.calcStatus()).isEqualTo(0);
        assertThat(unknownDomain.calcDetail()).contains("\"status\":\"incomplete\"").contains("CDR.MEM");

        ScoringService.Outcome missingDomain = service.compute(def,
                List.of(resp("CDR.MEM", "1"), resp("CDR.ORI", "1"), resp("CDR.JUD", "1"),
                        resp("CDR.SOC", "1"), resp("CDR.HOM", "1")));
        assertThat(missingDomain.totalScore()).isNull();
        assertThat(missingDomain.calcDetail()).contains("CDR.PER");
    }

    // ---------- 二期：非法 derived / rule 定义 ----------

    @Test
    void invalidDerivedAndRuleDefinitionsAreRejected() {
        String item = "[{\"code\":\"T.A\",\"type\":\"radio\",\"options\":[{\"code\":\"Y\",\"label\":\"是\",\"score\":1}]}]";
        assertDefinitionInvalid("{\"sections\":[{\"items\":" + item + "}],\"scoring\":{\"mode\":\"derived\"}}");
        assertDefinitionInvalid("{\"sections\":[{\"items\":" + item + "}],\"scoring\":{\"mode\":\"derived\","
                + "\"derived\":{\"components\":[{\"id\":\"c1\",\"label\":\"x\",\"expr\":\"T.A\"}]}}}");
        assertDefinitionInvalid("{\"sections\":[{\"items\":" + item + "}],\"scoring\":{\"mode\":\"rule\"}}");
        assertDefinitionInvalid("{\"sections\":[{\"items\":" + item + "}],\"scoring\":{\"mode\":\"rule\","
                + "\"rule\":{\"type\":\"cdr\",\"domains\":[{\"id\":\"memory\",\"item\":\"T.A\"}],\"main\":\"memory\"}}}");
        assertDefinitionInvalid("{\"sections\":[{\"items\":" + item + "}],\"scoring\":{\"mode\":\"derived\","
                + "\"derived\":{\"vars\":[{\"id\":\"a\",\"expr\":\"b\"},{\"id\":\"b\",\"expr\":\"a\"}],"
                + "\"components\":[{\"id\":\"c1\",\"label\":\"x\",\"expr\":\"a\"}],\"total\":\"c1\"}}}");

        String scoreFour = "[{\"code\":\"T.A\",\"type\":\"radio\",\"options\":[{\"code\":\"Y\",\"label\":\"是\",\"score\":4}]}]";
        String badDomain = "{\"sections\":[{\"items\":" + scoreFour + "}],\"scoring\":{\"mode\":\"rule\","
                + "\"rule\":{\"type\":\"cdr\",\"domains\":["
                + "{\"id\":\"memory\",\"item\":\"T.A\"},{\"id\":\"orientation\",\"item\":\"T.A\"},"
                + "{\"id\":\"judgment\",\"item\":\"T.A\"},{\"id\":\"social\",\"item\":\"T.A\"},"
                + "{\"id\":\"home\",\"item\":\"T.A\"},{\"id\":\"personal\",\"item\":\"T.A\"}],\"main\":\"memory\"}}}";
        assertThatThrownBy(() -> service.compute(badDomain, List.of(resp("T.A", "Y"))))
                .isInstanceOf(BusinessException.class)
                .extracting("code").isEqualTo(ScoringService.ERR_DEFINITION_INVALID);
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

    private static List<ItemResponse> psqi(String bed, String minutes, String wake, String hours,
                                           String q05a, String others05, String q06, String q07,
                                           String q08, String q09) {
        List<ItemResponse> out = new ArrayList<>();
        out.add(num("PSQI.01", "\"" + bed + "\""));
        out.add(num("PSQI.02", minutes));
        out.add(num("PSQI.03", "\"" + wake + "\""));
        out.add(num("PSQI.04", hours));
        out.add(resp("PSQI.05A", q05a));
        for (char c = 'B'; c <= 'J'; c++) {
            out.add(resp("PSQI.05" + c, others05));
        }
        out.add(resp("PSQI.06", q06));
        out.add(resp("PSQI.07", q07));
        out.add(resp("PSQI.08", q08));
        out.add(resp("PSQI.09", q09));
        return out;
    }

    private static List<ItemResponse> moca(String exec, String vfN, String ori, String calc, String abs,
                                           String dr, String vsN, String nam, String att1, String att2) {
        List<ItemResponse> out = new ArrayList<>();
        out.add(resp("MOCA.EXEC.1", exec));
        out.add(num("MOCA.VF.N", vfN));
        for (int i = 1; i <= 6; i++) out.add(resp("MOCA.OR." + i, ori));
        out.add(num("MOCA.CALC.N", calc));
        for (int i = 1; i <= 3; i++) out.add(resp("MOCA.ABS." + i, abs));
        for (int i = 1; i <= 5; i++) out.add(resp(String.format("MOCA.DR.%02d", i), dr));
        out.add(num("MOCA.VS.N", vsN));
        for (int i = 1; i <= 4; i++) out.add(resp("MOCA.NAM." + i, nam));
        out.add(num("MOCA.ATT.1", att1));
        out.add(num("MOCA.ATT.2", att2));
        return out;
    }

    private static List<ItemResponse> cdr(String mem, String ori, String jud, String soc,
                                          String hom, String per) {
        return List.of(
                resp("CDR.MEM", mem), resp("CDR.ORI", ori), resp("CDR.JUD", jud),
                resp("CDR.SOC", soc), resp("CDR.HOM", hom), resp("CDR.PER", per));
    }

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
