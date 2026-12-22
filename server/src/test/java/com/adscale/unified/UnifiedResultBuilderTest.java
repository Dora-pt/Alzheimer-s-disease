package com.adscale.unified;

import com.adscale.common.BusinessException;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.TextNode;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class UnifiedResultBuilderTest {

    private static final JsonNodeFactory NF = JsonNodeFactory.instance;

    private final UnifiedDictionary dictionary = new UnifiedDictionary();

    @Test
    void mapsAdasRecallAndSkipsUnmappedFields() {
        Map<String, UnifiedResultRow> rows = build("ADAS",
                choice("ADAS.Q1.T01.W01", "Y"),
                choice("ADAS.Q1.T01.W02", "N"),
                choice("ADAS.Q7.T01.W01", "Y"),
                choice("ADAS.Q8", "3"),
                choice("ADAS.Q9", "5"),
                choice("ADAS.Q4.S01", "1"));
        assertThat(rows.keySet()).containsExactlyInAnyOrder(
                "q1_r1[w01].recalled", "q1_r1[w02].recalled", "q7_r1[w01].seen", "q8_score", "q9_score");

        UnifiedResultRow q1 = rows.get("q1_r1[w01].recalled");
        assertThat(q1.valueType()).isEqualTo("choice");
        assertThat(q1.valueJson()).isEqualTo("\"1\"");
        assertThat(q1.answerState()).isEqualTo("answered");
        assertThat(q1.optionCode()).isNull();
        assertThat(q1.occurrenceKey()).isEqualTo("default");
        assertThat(q1.purpose()).isEqualTo("response");
        assertThat(rows.get("q1_r1[w02].recalled").valueJson()).isEqualTo("\"0\"");

        assertThat(rows.get("q7_r1[w01].seen").valueJson()).isEqualTo("\"1\"");

        UnifiedResultRow q8 = rows.get("q8_score");
        assertThat(q8.purpose()).isEqualTo("rating");
        assertThat(q8.valueType()).isEqualTo("number");
        assertThat(q8.valueJson()).isEqualTo("3");
        assertThat(rows.get("q9_score").valueJson()).isEqualTo("5");
    }

    @Test
    void rejectsInvalidAdasValues() {
        assertInvalid(() -> build("ADAS", choice("ADAS.Q1.T01.W01", "Y"), choice("ADAS.Q8", "6")));
        assertInvalid(() -> build("ADAS", choice("ADAS.Q1.T01.W01", "Y"), choice("ADAS.Q9", "-1")));
        assertInvalid(() -> build("ADAS", choice("ADAS.Q1.T01.W01", "X")));
    }

    @Test
    void adasDerivedScoresWhenComplete() {
        List<LocalAnswer> answers = new ArrayList<>();
        // Q1：T01 全错 10，T02 全对 0，T03 仅 W01 对 -> 9；平均 (10+0+9)/3 = 6.33
        for (int w = 1; w <= 10; w++) {
            answers.add(choice(String.format("ADAS.Q1.T01.W%02d", w), "N"));
            answers.add(choice(String.format("ADAS.Q1.T02.W%02d", w), "Y"));
            answers.add(choice(String.format("ADAS.Q1.T03.W%02d", w), w == 1 ? "Y" : "N"));
        }
        // Q2 17 项前 5 错 -> 错误数 5 对应 1 分
        for (int i = 1; i <= 17; i++) {
            answers.add(choice(String.format("ADAS.Q2.I%02d", i), i <= 5 ? "N" : "Y"));
        }
        // Q3 前 2 项错 -> 2 分
        for (int i = 1; i <= 5; i++) {
            answers.add(choice(String.format("ADAS.Q3.S%02d", i), i <= 2 ? "N" : "Y"));
        }
        // Q5 全对 -> 0 分
        for (int i = 1; i <= 5; i++) {
            answers.add(choice(String.format("ADAS.Q5.P%02d", i), "Y"));
        }
        // Q6 全错 -> 8 分
        for (int i = 1; i <= 8; i++) {
            answers.add(choice(String.format("ADAS.Q6.O%02d", i), "N"));
        }
        // Q7：T01 目标词全答否 -> 12，T02 全答是 -> 0，T03 前 4 个目标词答否 -> 4；平均 5.33
        int[][] targets = {
                {1, 3, 6, 7, 8, 12, 13, 16, 17, 20, 21, 23},
                {2, 5, 6, 7, 8, 10, 13, 15, 16, 17, 18, 23},
                {2, 5, 7, 9, 11, 12, 13, 15, 18, 20, 21, 22}};
        List<Integer> t03FirstFour = List.of(2, 5, 7, 9);
        for (int r = 1; r <= 3; r++) {
            for (int w = 1; w <= 24; w++) {
                boolean target = false;
                for (int t : targets[r - 1]) {
                    if (t == w) {
                        target = true;
                        break;
                    }
                }
                String code = "Y";
                if (r == 1 && target) {
                    code = "N";
                } else if (r == 3 && t03FirstFour.contains(w)) {
                    code = "N";
                }
                answers.add(choice(String.format("ADAS.Q7.T%02d.W%02d", r, w), code));
            }
        }

        Map<String, UnifiedResultRow> rows = build("ADAS", answers);
        assertThat(rows.get("q1_r1_missed").valueJson()).isEqualTo("10");
        assertThat(rows.get("q1_r2_missed").valueJson()).isEqualTo("0");
        assertThat(rows.get("q1_r3_missed").valueJson()).isEqualTo("9");
        assertThat(rows.get("q1_score").valueJson()).isEqualTo("6.33");
        assertThat(rows.get("q1_score").purpose()).isEqualTo("derived");
        assertThat(rows.get("q2_score").valueJson()).isEqualTo("1");
        assertThat(rows.get("q3_score").valueJson()).isEqualTo("2");
        assertThat(rows.get("q5_score").valueJson()).isEqualTo("0");
        assertThat(rows.get("q6_score").valueJson()).isEqualTo("8");
        assertThat(rows.get("q7_r1_target_errors").valueJson()).isEqualTo("12");
        assertThat(rows.get("q7_r2_target_errors").valueJson()).isEqualTo("0");
        assertThat(rows.get("q7_r3_target_errors").valueJson()).isEqualTo("4");
        assertThat(rows.get("q7_score").valueJson()).isEqualTo("5.33");
        // q4_score 口径不一致、total_score 依赖 q4_score，均不生成
        assertThat(rows).doesNotContainKey("q4_score");
        assertThat(rows).doesNotContainKey("total_score");

        List<LocalAnswer> withNa = new ArrayList<>(answers);
        withNa.removeIf(a -> a.itemCode().equals("ADAS.Q1.T03.W01"));
        withNa.add(na("ADAS.Q1.T03.W01"));
        Map<String, UnifiedResultRow> partial = build("ADAS", withNa);
        assertThat(partial).doesNotContainKey("q1_r3_missed");
        assertThat(partial).doesNotContainKey("q1_score");

        List<LocalAnswer> missingQ7 = new ArrayList<>(answers);
        missingQ7.removeIf(a -> a.itemCode().equals("ADAS.Q7.T02.W24"));
        Map<String, UnifiedResultRow> partialQ7 = build("ADAS", missingQ7);
        assertThat(partialQ7).doesNotContainKey("q7_r2_target_errors");
        assertThat(partialQ7).doesNotContainKey("q7_score");
        assertThat(partialQ7.get("q7_r1_target_errors").valueJson()).isEqualTo("12");
    }

    @Test
    void isNaWritesNaRowWithoutValue() {
        Map<String, UnifiedResultRow> rows = build("ADAS",
                na("ADAS.Q1.T01.W01"),
                choice("ADAS.Q1.T01.W02", "Y"));
        UnifiedResultRow missing = rows.get("q1_r1[w01].recalled");
        assertThat(missing.answerState()).isEqualTo("na");
        assertThat(missing.valueJson()).isNull();
        assertThat(missing.optionCode()).isNull();
        assertThat(rows.get("q1_r1[w02].recalled").answerState()).isEqualTo("answered");
    }

    @Test
    void mapsCdrConversionsAndMissingStates() {
        Map<String, UnifiedResultRow> rows = build("CDR",
                choice("CDR.IM.01", "N"),
                choice("CDR.IM.02", "Y"),
                choice("CDR.IM.03", "2"),
                choice("CDR.IJ.04", "4"),
                choice("CDR.IO.01", "9"),
                choice("CDR.IS.01", "9"),
                choice("CDR.MEM", "0.5"),
                choice("CDR.ORI", "9"),
                choice("CDR.GLOBAL", "2"),
                choice("CDR.SM.01", "Y"),
                choice("CDR.SO.01", "N"),
                choice("CDR.SJ.05", "Y"),
                choice("CDR.SJ.01", "1"),
                text("CDR.IM.10", "3"),
                text("CDR.IM.12", "1950-05-01"),
                number("CDR.SB", "3.50"),
                choice("CDR.SM.04", "1"));

        assertThat(rows.get("im_1").valueJson()).isEqualTo("\"1\"");
        assertThat(rows.get("im_1a").valueJson()).isEqualTo("\"2\"");
        assertThat(rows.get("im_2").valueJson()).isEqualTo("\"2\"");
        assertThat(rows.get("ij_4").valueJson()).isEqualTo("\"9\"");

        UnifiedResultRow io1 = rows.get("io_1");
        assertThat(io1.answerState()).isEqualTo("unknown");
        assertThat(io1.valueJson()).isNull();
        assertThat(io1.optionCode()).isEqualTo("9");

        UnifiedResultRow ic1 = rows.get("ic_1");
        assertThat(ic1.answerState()).isEqualTo("not_applicable");
        assertThat(ic1.valueJson()).isNull();
        assertThat(ic1.optionCode()).isEqualTo("9");

        UnifiedResultRow memory = rows.get("memory_level");
        assertThat(memory.valueType()).isEqualTo("number");
        assertThat(memory.valueJson()).isEqualTo("0.5");
        assertThat(memory.purpose()).isEqualTo("rating");

        UnifiedResultRow ori = rows.get("orientation_level");
        assertThat(ori.answerState()).isEqualTo("unknown");
        assertThat(ori.valueJson()).isNull();
        assertThat(ori.optionCode()).isNull();

        assertThat(rows.get("global_cdr").valueJson()).isEqualTo("2");
        assertThat(rows.get("pm_1").valueJson()).isEqualTo("\"2\"");
        assertThat(rows.get("po_1_judgment").valueJson()).isEqualTo("\"2\"");
        assertThat(rows.get("pj_5").valueJson()).isEqualTo("\"1\"");
        assertThat(rows.get("pj_1").valueJson()).isEqualTo("\"1\"");

        assertThat(rows.get("im_9_week").valueJson()).isEqualTo("\"3\"");
        assertThat(rows.get("im_birth_date").valueJson()).isEqualTo("\"1950-05-01\"");
        assertThat(rows.get("cdr_sb").valueJson()).isEqualTo("3.5");
        assertThat(rows).doesNotContainKey("pm_4");
    }

    @Test
    void rejectsInvalidCdrInput() {
        assertInvalid(() -> build("CDR", choice("CDR.IM.01", "N"), number("CDR.SB", "3.25")));
        assertInvalid(() -> build("CDR", choice("CDR.IM.01", "N"), choice("CDR.IJ.04", "4X")));
        assertInvalid(() -> build("CDR", choice("CDR.IM.01", "N"), choice("CDR.MEM", "5")));
    }

    @Test
    void mapsEdinHandedness() {
        Map<String, UnifiedResultRow> rows = build("H1-EDIN",
                choice("EDIN.01", "L"),
                choice("EDIN.02", "B"),
                choice("EDIN.03", "R"));
        assertThat(rows.get("movements[write].hand").valueJson()).isEqualTo("\"2/0\"");
        assertThat(rows.get("movements[draw].hand").valueJson()).isEqualTo("\"1/1\"");
        assertThat(rows.get("movements[throw].hand").valueJson()).isEqualTo("\"0/2\"");
        assertThat(rows).doesNotContainKey("laterality_index");
        assertInvalid(() -> build("H1-EDIN", choice("EDIN.01", "X")));
    }

    @Test
    void edinLateralityIndexWhenAllItemsAnswered() {
        List<LocalAnswer> answers = new ArrayList<>();
        for (int i = 1; i <= 10; i++) {
            String code = i <= 6 ? "R" : i <= 8 ? "B" : "L";
            answers.add(choice(String.format("EDIN.%02d", i), code));
        }
        Map<String, UnifiedResultRow> rows = build("H1-EDIN", answers);
        assertThat(rows.get("laterality_index").valueJson()).isEqualTo("20");
        assertThat(rows.get("laterality_index").purpose()).isEqualTo("derived");

        List<LocalAnswer> withNa = new ArrayList<>(answers);
        withNa.set(0, na("EDIN.01"));
        Map<String, UnifiedResultRow> partial = build("H1-EDIN", withNa);
        assertThat(partial).doesNotContainKey("laterality_index");
    }

    @Test
    void mapsMmseChoicesToNumbers() {
        Map<String, UnifiedResultRow> rows = build("H2-MMSE",
                choice("MMSE.2.1", "Y"),
                choice("MMSE.2.2", "N"),
                na("MMSE.2.3"));
        assertThat(rows.get("score_01").valueJson()).isEqualTo("1");
        assertThat(rows.get("score_02").valueJson()).isEqualTo("0");
        UnifiedResultRow naRow = rows.get("score_03");
        assertThat(naRow.answerState()).isEqualTo("na");
        assertThat(naRow.valueJson()).isNull();
        assertThat(rows).doesNotContainKey("score_04");
        assertThat(rows).doesNotContainKey("total");
        assertInvalid(() -> build("H2-MMSE", choice("MMSE.2.1", "1")));
    }

    @Test
    void mmseTotalWhenAllItemsAnswered() {
        List<LocalAnswer> answers = new ArrayList<>();
        for (int i = 1; i <= 30; i++) {
            answers.add(choice("MMSE.2." + i, i <= 5 ? "N" : "Y"));
        }
        Map<String, UnifiedResultRow> rows = build("H2-MMSE", answers);
        assertThat(rows.get("total").valueJson()).isEqualTo("25");
        assertThat(rows.get("total").purpose()).isEqualTo("derived");

        List<LocalAnswer> withNa = new ArrayList<>(answers);
        withNa.set(0, na("MMSE.2.1"));
        Map<String, UnifiedResultRow> partial = build("H2-MMSE", withNa);
        assertThat(partial).doesNotContainKey("total");
    }

    @Test
    void mapsAvltLearningDelayedAndDerived() {
        List<LocalAnswer> answers = new ArrayList<>();
        // 第 1 轮全答：大衣(01) 与 海棠(03) 答 Y
        for (int w = 1; w <= 12; w++) {
            boolean hit = w == 1 || w == 3;
            answers.add(choice(String.format("AVLT.N1.W%02d", w), hit ? "Y" : "N"));
        }
        // 第 2 轮只答一部分，不写 hits/derived
        answers.add(choice("AVLT.N2.W01", "Y"));
        answers.add(number("AVLT.N6.C01", "3"));
        answers.add(number("AVLT.N6.C02", "4"));
        answers.add(number("AVLT.N6.C03", "5"));
        for (int i = 0; i < 24; i++) {
            String local = avltRecogLocal(i);
            boolean target = avltTargets().contains(local);
            answers.add(choice(String.format("AVLT.N7.W%02d", i + 1), target ? "OLD" : "NEW"));
        }
        Map<String, UnifiedResultRow> rows = build("H3-AVLT", answers);

        UnifiedResultRow hits = rows.get("learning[n1].hits");
        assertThat(hits.valueType()).isEqualTo("choices");
        assertThat(hits.valueJson()).isEqualTo("[\"01\",\"03\"]");
        assertThat(rows.get("n1_correct").valueJson()).isEqualTo("2");
        assertThat(rows).doesNotContainKey("learning[n2].hits");
        assertThat(rows).doesNotContainKey("n2_correct");
        assertThat(rows.get("n6_correct").valueJson()).isEqualTo("12");

        assertThat(rows).hasSize(1 + 1 + 1 + 24 + 2);
        assertThat(rows.get("recognition[r08].answer").valueJson()).isEqualTo("\"1\"");
        assertThat(rows.get("recognition[l02].answer").valueJson()).isEqualTo("\"0\"");
        assertThat(rows.get("n7_left").valueJson()).isEqualTo("12");
        assertThat(rows.get("n7_right").valueJson()).isEqualTo("12");
        assertThat(rows).doesNotContainKey("paper_total");
    }

    @Test
    void avltAllNoRoundWritesEmptyHitsAndZeroCorrect() {
        List<LocalAnswer> answers = new ArrayList<>();
        for (int w = 1; w <= 12; w++) {
            answers.add(choice(String.format("AVLT.N1.W%02d", w), "N"));
            answers.add(choice(String.format("AVLT.N4.W%02d", w), "N"));
        }
        Map<String, UnifiedResultRow> rows = build("H3-AVLT", answers);
        assertThat(rows.get("learning[n1].hits").valueJson()).isEqualTo("[]");
        assertThat(rows.get("n1_correct").valueJson()).isEqualTo("0");
        assertThat(rows.get("delayed[n4].hits").valueJson()).isEqualTo("[]");
        assertThat(rows.get("n4_correct").valueJson()).isEqualTo("0");
        assertThat(rows).doesNotContainKey("n7_left");
        assertThat(rows).doesNotContainKey("n7_right");
    }

    @Test
    void avltRecognitionNaBreaksCompletenessButKeepsRow() {
        List<LocalAnswer> answers = new ArrayList<>();
        for (int w = 1; w <= 12; w++) {
            answers.add(choice(String.format("AVLT.N1.W%02d", w), "N"));
        }
        for (int i = 0; i < 24; i++) {
            String local = avltRecogLocal(i);
            boolean target = avltTargets().contains(local);
            if (i == 0) {
                answers.add(na("AVLT.N7.W01"));
            } else {
                answers.add(choice(String.format("AVLT.N7.W%02d", i + 1), target ? "OLD" : "NEW"));
            }
        }
        Map<String, UnifiedResultRow> rows = build("H3-AVLT", answers);
        UnifiedResultRow first = rows.get("recognition[r08].answer");
        assertThat(first.answerState()).isEqualTo("na");
        assertThat(first.valueJson()).isNull();
        assertThat(rows).doesNotContainKey("n7_left");
        assertThat(rows).doesNotContainKey("n7_right");
        assertInvalid(() -> build("H3-AVLT",
                choice("AVLT.N1.W01", "MAYBE")));
    }

    @Test
    void mapsVftAndSkipsUnmappedScales() {
        Map<String, UnifiedResultRow> rows = build("H4-VFT",
                number("VFT.T60", "15"),
                text("VFT.RAW", "猫"));
        assertThat(rows.keySet()).containsExactly("correct_count");
        assertThat(rows.get("correct_count").purpose()).isEqualTo("rating");
        assertThat(rows.get("correct_count").valueJson()).isEqualTo("15");

        assertThat(UnifiedResultBuilder.build("UNKNOWN", List.of(choice("X", "Y")), dictionary)).isEmpty();
        assertInvalid(() -> build("H4-VFT", List.of()));
    }

    @Test
    void mapsBntRecognitionAndTotal() {
        List<LocalAnswer> answers = bntAll("N", "N", "A");
        // 图卡 2「树」自发命名正确，三选一选 B -> item_01 recognition "2"
        replace(answers, choice("BNT.02.NAM", "Y"), choice("BNT.02.CHO", "B"));
        // 图卡 3「笔」提示后命名正确，三选一选 C -> item_02 recognition "3"
        replace(answers, choice("BNT.03.CUE", "Y"), choice("BNT.03.CHO", "C"));
        // 图卡 57「花棚」自发命名正确，三选一选 A -> item_28 recognition "1"
        replace(answers, choice("BNT.57.NAM", "Y"));
        // 图卡 60「算盘」仅三选一选 B -> item_30 recognition "2"（三选一不计入总分）
        replace(answers, choice("BNT.60.CHO", "B"));
        // 图卡 8「花」自发命名正确，三选一误选 A -> item_04 recognition "1"（存患者所选，不判对错）
        replace(answers, choice("BNT.08.NAM", "Y"), choice("BNT.08.CHO", "A"));

        Map<String, UnifiedResultRow> rows = build("H5-BNT", answers);
        UnifiedResultRow total = rows.get("total");
        assertThat(total.purpose()).isEqualTo("derived");
        assertThat(total.valueJson()).isEqualTo("4");
        assertThat(rows.get("cards[item_01].recognition").valueJson()).isEqualTo("\"2\"");
        assertThat(rows.get("cards[item_02].recognition").valueJson()).isEqualTo("\"3\"");
        assertThat(rows.get("cards[item_04].recognition").valueJson()).isEqualTo("\"1\"");
        assertThat(rows.get("cards[item_28].recognition").valueJson()).isEqualTo("\"1\"");
        assertThat(rows.get("cards[item_30].recognition").valueJson()).isEqualTo("\"2\"");
        assertThat(rows).doesNotContainKey("cards[item_01].spontaneous");
        assertThat(rows).doesNotContainKey("cards[item_01].semantic_reply");
        assertThat(rows).hasSize(31);
    }

    @Test
    void bntNaAndIncompleteHandling() {
        // 自发命名正确、提示后命名 NA：仍计 1 分，semantic_reply 写缺失
        List<LocalAnswer> answers = bntAll("N", "N", "A");
        replace(answers, choice("BNT.02.NAM", "Y"), na("BNT.02.CUE"), na("BNT.02.CHO"));
        Map<String, UnifiedResultRow> rows = build("H5-BNT", answers);
        assertThat(rows.get("total").valueJson()).isEqualTo("1");
        assertThat(rows.get("cards[item_01].semantic_reply").answerState()).isEqualTo("na");
        assertThat(rows.get("cards[item_01].recognition").answerState()).isEqualTo("na");

        // 自发命名答错且提示后命名未作答：无法计分，缺 core
        List<LocalAnswer> incomplete = bntAll("N", "N", "A");
        incomplete.removeIf(a -> a.itemCode().equals("BNT.02.CUE"));
        assertThatThrownBy(() -> build("H5-BNT", incomplete))
                .isInstanceOfSatisfying(BusinessException.class, e -> {
                    assertThat(e.getCode()).isEqualTo(UnifiedResultBuilder.INVALID_CODE);
                    assertThat(e.getMessage()).contains("H5-BNT");
                });

        // 图卡自发命名 NA：无法计分
        List<LocalAnswer> naNam = bntAll("N", "N", "A");
        replace(naNam, na("BNT.02.NAM"));
        assertInvalid(() -> build("H5-BNT", naNam));

        // 非法选项
        List<LocalAnswer> invalid = bntAll("N", "N", "A");
        replace(invalid, choice("BNT.02.NAM", "X"));
        assertInvalid(() -> build("H5-BNT", invalid));

        List<LocalAnswer> invalidCho = bntAll("N", "N", "A");
        replace(invalidCho, choice("BNT.02.CHO", "D"));
        assertInvalid(() -> build("H5-BNT", invalidCho));
    }

    @Test
    void mapsSttDurations() {
        Map<String, UnifiedResultRow> rows = build("H6-STT",
                number("STT.A.P1.SEC", "12"),
                number("STT.A.T1.SEC", "45"),
                number("STT.B.T1.SEC", "0"),
                number("STT.B.HINT", "2"));
        UnifiedResultRow d = rows.get("a_test_elapsed");
        assertThat(d.valueType()).isEqualTo("duration");
        assertThat(d.valueJson()).isEqualTo("45");
        assertThat(rows.get("a_practice_elapsed").valueJson()).isEqualTo("12");
        assertThat(rows.get("b_test_elapsed").valueJson()).isEqualTo("0");
        assertThat(rows).doesNotContainKey("b_practice_elapsed");
        assertThat(rows).hasSize(3);
        assertInvalid(() -> build("H6-STT", number("STT.A.T1.SEC", "45.5")));
        assertInvalid(() -> build("H6-STT", number("STT.A.T1.SEC", "-1")));
    }

    @Test
    void mapsGdsChoices() {
        Map<String, UnifiedResultRow> rows = build("H7-GDS",
                choice("GDS.01", "Y"),
                choice("GDS.02", "Y"));
        assertThat(rows.get("q1").valueJson()).isEqualTo("\"1\"");
        assertThat(rows.get("q2").valueJson()).isEqualTo("\"1\"");
        // 第 1 题反向计分：答“是”记 0 分；第 2 题正向：答“是”记 1 分
        assertThat(rows.get("q1_score").valueJson()).isEqualTo("0");
        assertThat(rows.get("q2_score").valueJson()).isEqualTo("1");
        assertThat(rows.get("q1_score").purpose()).isEqualTo("derived");
        assertThat(rows).hasSize(4);
        assertThat(rows).doesNotContainKey("total");
        assertInvalid(() -> build("H7-GDS", choice("GDS.01", "1")));
    }

    @Test
    void gdsTotalWhenAllItemsAnswered() {
        List<LocalAnswer> answers = new ArrayList<>();
        for (int i = 1; i <= 15; i++) {
            answers.add(choice(String.format("GDS.%02d", i), "Y"));
        }
        Map<String, UnifiedResultRow> rows = build("H7-GDS", answers);
        // 反向条目 1/5/7/11/13 各得 0 分，其余 10 题各得 1 分
        assertThat(rows.get("q5_score").valueJson()).isEqualTo("0");
        assertThat(rows.get("q13_score").valueJson()).isEqualTo("0");
        assertThat(rows.get("total").valueJson()).isEqualTo("10");

        List<LocalAnswer> withNa = new ArrayList<>(answers);
        withNa.set(0, na("GDS.01"));
        Map<String, UnifiedResultRow> partial = build("H7-GDS", withNa);
        assertThat(partial.get("q1").answerState()).isEqualTo("na");
        assertThat(partial).doesNotContainKey("q1_score");
        assertThat(partial).doesNotContainKey("total");
    }

    @Test
    void mapsMesScoresAndGestures() {
        Map<String, UnifiedResultRow> rows = build("H8-MES",
                number("MES.N1", "7"),
                number("MES.N2", "3"),
                number("MES.FLU", "4"),
                number("MES.HAND.R", "5"),
                number("MES.HAND.L", "6"),
                number("MES.TAP1.SEC", "30"));
        assertThat(rows.get("n1_score").valueJson()).isEqualTo("7");
        assertThat(rows.get("n2_score").valueJson()).isEqualTo("3");
        assertThat(rows.get("kitchen_score").valueJson()).isEqualTo("4");
        assertThat(rows.get("gestures_score").valueJson()).isEqualTo("11");
        assertThat(rows).doesNotContainKey("learning[n1].points");
        assertThat(rows).doesNotContainKey("total_score");

        Map<String, UnifiedResultRow> oneHand = build("H8-MES",
                number("MES.N1", "7"),
                number("MES.HAND.R", "5"));
        assertThat(oneHand).doesNotContainKey("gestures_score");

        assertInvalid(() -> build("H8-MES", number("MES.N1", "11")));
        assertInvalid(() -> build("H8-MES", number("MES.N2", "3")));
    }

    @Test
    void mesTotalWhenAllScoresEntered() {
        Map<String, UnifiedResultRow> rows = build("H8-MES",
                number("MES.N1", "7"),
                number("MES.N2", "8"),
                number("MES.N3", "9"),
                number("MES.FLU", "4"),
                number("MES.TAP1", "5"),
                number("MES.REC4", "6"),
                number("MES.HAND.R", "5"),
                number("MES.HAND.L", "6"),
                number("MES.TAP2", "7"),
                number("MES.REC5", "8"));
        assertThat(rows.get("total_score").valueJson()).isEqualTo("65");
        assertThat(rows.get("total_score").purpose()).isEqualTo("derived");
    }

    @Test
    void mapsScdABaselineProfile() {
        Map<String, UnifiedResultRow> rows = build("SCD-A",
                choice("SCD.A1", "2"),
                number("SCD.A2", "12"),
                text("SCD.A3", "2020-03-05"),
                choice("SCD.A9.1", "1"),
                options("SCD.A9.2", "3", "1"),
                text("SCD.PHONE1", "13800000000"));
        assertThat(rows.get("a1").valueJson()).isEqualTo("\"2\"");
        assertThat(rows.get("a2").valueJson()).isEqualTo("12");
        UnifiedResultRow a3 = rows.get("a3");
        assertThat(a3.valueType()).isEqualTo("date");
        assertThat(a3.valueJson()).isEqualTo("\"2020-03-05\"");
        assertThat(rows.get("a9_1").valueJson()).isEqualTo("\"1\"");
        assertThat(rows.get("a9_2").valueType()).isEqualTo("choices");
        assertThat(rows.get("a9_2").valueJson()).isEqualTo("[\"1\",\"3\"]");
        assertThat(rows).doesNotContainKey("phone1");

        Map<String, UnifiedResultRow> naOnly = build("SCD-A",
                choice("SCD.A1", "1"),
                number("SCD.A2", "9"),
                options("SCD.A9.2", "9"));
        assertThat(naOnly.get("a9_2").valueJson()).isEqualTo("[\"6\"]");

        assertInvalid(() -> build("SCD-A", choice("SCD.A1", "1"), number("SCD.A2", "9"),
                options("SCD.A9.2", "9", "1")));
        assertInvalid(() -> build("SCD-A", choice("SCD.A1", "1"), number("SCD.A2", "9"),
                options("SCD.A9.2")));
        assertInvalid(() -> build("SCD-A", choice("SCD.A1", "1"), number("SCD.A2", "9"),
                text("SCD.A3", "2020/03/05")));
        assertInvalid(() -> build("SCD-A", choice("SCD.A1", "1"), number("SCD.A2", "9"),
                text("SCD.A3", "0999-01-01")));
        assertInvalid(() -> build("SCD-A", choice("SCD.A1", "1"), number("SCD.A2", "-1")));
    }

    @Test
    void mapsScdDFrequencyAndYesNo() {
        Map<String, UnifiedResultRow> rows = build("SCD-D",
                choice("SCD.D01", "Y"),
                choice("SCD.D02", "N"),
                choice("SCD.D04", "3"),
                choice("SCD.D05", "2"),
                choice("SCD.D07", "1"),
                choice("SCD.D09", "N"));
        assertThat(rows.get("q1").valueJson()).isEqualTo("\"1\"");
        assertThat(rows.get("q2").valueJson()).isEqualTo("\"2\"");
        assertThat(rows.get("q4").valueJson()).isEqualTo("\"1\"");
        assertThat(rows.get("q5").valueJson()).isEqualTo("\"2\"");
        assertThat(rows.get("q7").valueJson()).isEqualTo("\"3\"");
        assertThat(rows.get("q9").valueJson()).isEqualTo("\"2\"");
        assertThat(rows).doesNotContainKey("total");
        assertInvalid(() -> build("SCD-D", choice("SCD.D06", "Y")));
        assertInvalid(() -> build("SCD-D", choice("SCD.D01", "1")));
    }

    @Test
    void scdDTotalWhenAllItemsAnswered() {
        Map<String, UnifiedResultRow> rows = build("SCD-D",
                choice("SCD.D01", "Y"),
                choice("SCD.D02", "N"),
                choice("SCD.D03", "Y"),
                choice("SCD.D04", "3"),
                choice("SCD.D05", "2"),
                choice("SCD.D06", "N"),
                choice("SCD.D07", "1"),
                choice("SCD.D08", "Y"),
                choice("SCD.D09", "N"));
        // 1 + 0 + 1 + 1 + 0.5 + 0 + 0 + 1 + 0 = 4.5
        assertThat(rows.get("total").valueJson()).isEqualTo("4.5");
        assertThat(rows.get("total").purpose()).isEqualTo("derived");
    }

    @Test
    void mapsScdEStructuredInterview() {
        Map<String, UnifiedResultRow> rows = build("SCD-E",
                choice("SCD.E1", "Y"),
                choice("SCD.E2", "N"),
                choice("SCD.EI.1", "Y"),
                choice("SCD.EI.1.A", "1"),
                choice("SCD.EI.1.B", "2"),
                choice("SCD.EI.1.C", "0"),
                choice("SCD.EI.1.D", "1"),
                number("SCD.EI.1.E", "6"),
                text("SCD.EI.5.T", "其他主诉"),
                choice("SCD.IN.0", "3"),
                choice("SCD.IN.1", "2"),
                choice("SCD.IN.Q1", "Y"),
                choice("SCD.IN.Q1.A", "2"),
                choice("SCD.IN.Q2", "N"),
                choice("SCD.AD.1", "Y"),
                choice("SCD.AD.2", "N"),
                choice("SCD.AD.3", "3"),
                choice("SCD.AD.4", "4"));
        assertThat(rows.get("initial_memory").valueJson()).isEqualTo("\"1\"");
        assertThat(rows.get("initial_language").valueJson()).isEqualTo("\"0\"");
        assertThat(rows.get("patient_memory.decline").valueJson()).isEqualTo("\"1\"");
        assertThat(rows.get("patient_memory.worry").valueJson()).isEqualTo("\"1\"");
        assertThat(rows.get("patient_memory.onset").valueJson()).isEqualTo("\"2\"");
        assertThat(rows.get("patient_memory.peers").valueJson()).isEqualTo("\"0\"");
        assertThat(rows.get("patient_memory.consulted").valueJson()).isEqualTo("\"1\"");
        assertThat(rows.get("patient_memory.months").valueJson()).isEqualTo("6");
        assertThat(rows.get("patient_other.description").valueJson()).isEqualTo("\"其他主诉\"");
        assertThat(rows.get("informant_status").valueJson()).isEqualTo("\"informant_refused\"");
        assertThat(rows.get("informant_relation").valueJson()).isEqualTo("\"child\"");
        assertThat(rows.get("informant_memory.decline").valueJson()).isEqualTo("\"1\"");
        assertThat(rows.get("informant_memory.onset").valueJson()).isEqualTo("\"2\"");
        assertThat(rows.get("informant_language.decline").valueJson()).isEqualTo("\"0\"");
        assertThat(rows.get("informant_language.onset")).isNull();
        assertThat(rows.get("additional_cause").valueJson()).isEqualTo("\"1\"");
        assertThat(rows.get("additional_fluctuation").valueJson()).isEqualTo("\"0\"");
        assertThat(rows.get("additional_onset").valueJson()).isEqualTo("\"chronic\"");
        assertThat(rows.get("additional_progress").valueJson()).isEqualTo("\"stepwise\"");

        Map<String, UnifiedResultRow> hasInformant = build("SCD-E",
                choice("SCD.E1", "Y"),
                choice("SCD.IN.0", "1"));
        assertThat(hasInformant).doesNotContainKey("informant_status");

        Map<String, UnifiedResultRow> noInformant = build("SCD-E",
                choice("SCD.E1", "Y"),
                choice("SCD.IN.0", "2"));
        assertThat(noInformant.get("informant_status").valueJson()).isEqualTo("\"no_informant\"");

        assertInvalid(() -> build("SCD-E", choice("SCD.E1", "Y"), na("SCD.IN.0")));
        assertInvalid(() -> build("SCD-E", choice("SCD.E1", "Y"), choice("SCD.IN.0", "9")));
        assertInvalid(() -> build("SCD-E", choice("SCD.E1", "Y"), choice("SCD.AD.3", "9")));
        assertInvalid(() -> build("SCD-E", choice("SCD.AD.1", "Y")));
    }

    @Test
    void numbersAreNormalizedAndThrowingIsBusinessError() {
        Map<String, UnifiedResultRow> rows = build("CDR",
                choice("CDR.IM.01", "N"),
                number("CDR.SB", "3.00"));
        assertThat(rows.get("cdr_sb").valueJson()).isEqualTo("3");
        assertInvalid(() -> build("CDR",
                choice("CDR.IM.01", "N"),
                new LocalAnswer("CDR.SB", new TextNode("3"), null, false)));
    }

    @Test
    void hamdMapsScoresAndSumsWhenComplete() {
        List<LocalAnswer> answers = new ArrayList<>();
        int total = 0;
        for (int i = 1; i <= 17; i++) {
            String code = i <= 3 ? "4" : "2";
            answers.add(choice(String.format("HAMD.%02d", i), code));
            total += i <= 3 ? 4 : 2;
        }
        Map<String, UnifiedResultRow> rows = build("F9-HAMD", answers);
        assertThat(rows.get("score_01").valueJson()).isEqualTo("4");
        assertThat(rows.get("score_01").purpose()).isEqualTo("rating");
        assertThat(rows.get("score_04").valueJson()).isEqualTo("2");
        assertThat(rows.get("score_17").valueJson()).isEqualTo("2");
        assertThat(rows.get("total").valueJson()).isEqualTo(String.valueOf(total));
        assertThat(rows.get("total").purpose()).isEqualTo("derived");

        answers.removeIf(a -> a.itemCode().equals("HAMD.17"));
        assertThat(build("F9-HAMD", answers)).doesNotContainKey("total");

        assertInvalid(() -> build("F9-HAMD", choice("HAMD.01", "4"), choice("HAMD.04", "3")));
    }

    @Test
    void hamaMapsScoresAndSumsWhenComplete() {
        List<LocalAnswer> answers = new ArrayList<>();
        int total = 0;
        for (int i = 1; i <= 14; i++) {
            String code = String.valueOf(i % 5);
            answers.add(choice(String.format("HAMA.%02d", i), code));
            total += i % 5;
        }
        Map<String, UnifiedResultRow> rows = build("F10-HAMA", answers);
        assertThat(rows.get("score_01").valueJson()).isEqualTo("1");
        assertThat(rows.get("score_05").valueJson()).isEqualTo("0");
        assertThat(rows.get("score_14").valueJson()).isEqualTo("4");
        assertThat(rows.get("total").valueJson()).isEqualTo(String.valueOf(total));

        answers.removeIf(a -> a.itemCode().equals("HAMA.07"));
        assertThat(build("F10-HAMA", answers)).doesNotContainKey("total");
    }

    @Test
    void faqTreatsNaAsZeroAndSums() {
        List<LocalAnswer> answers = new ArrayList<>();
        int total = 0;
        for (int i = 1; i <= 10; i++) {
            if (i == 3) {
                answers.add(choice("FAQ.03", "NA"));
            } else if (i == 7) {
                answers.add(na("FAQ.07"));
            } else {
                String code = String.valueOf(i % 4);
                answers.add(choice(String.format("FAQ.%02d", i), code));
                total += i % 4;
            }
        }
        Map<String, UnifiedResultRow> rows = build("H9-FAQ", answers);
        assertThat(rows.get("q3").answerState()).isEqualTo("na");
        assertThat(rows.get("q3").optionCode()).isEqualTo("NA");
        assertThat(rows.get("q3").valueJson()).isNull();
        assertThat(rows.get("q7").answerState()).isEqualTo("na");
        assertThat(rows.get("q7").optionCode()).isNull();
        assertThat(rows.get("q1").valueJson()).isEqualTo("\"1\"");
        assertThat(rows.get("total").valueJson()).isEqualTo(String.valueOf(total));

        answers.removeIf(a -> a.itemCode().equals("FAQ.10"));
        assertThat(build("H9-FAQ", answers)).doesNotContainKey("total");
        assertInvalid(() -> build("H9-FAQ", choice("FAQ.01", "9")));
    }

    @Test
    void ecogSkipsNaInItemSum() {
        List<LocalAnswer> answers = new ArrayList<>();
        int sum = 0;
        for (int i = 1; i <= 12; i++) {
            if (i == 5) {
                answers.add(choice("ECOG.05", "NA"));
            } else {
                String code = String.valueOf(i % 4 + 1);
                answers.add(choice(String.format("ECOG.%02d", i), code));
                sum += i % 4 + 1;
            }
        }
        Map<String, UnifiedResultRow> rows = build("H11-ECOG", answers);
        assertThat(rows.get("q5").answerState()).isEqualTo("na");
        assertThat(rows.get("q1").valueJson()).isEqualTo("\"2\"");
        assertThat(rows.get("item_sum").valueJson()).isEqualTo(String.valueOf(sum));
        assertInvalid(() -> build("H11-ECOG", choice("ECOG.01", "1"), choice("ECOG.02", "5")));
    }

    @Test
    void npiComputesProductsAndTotals() {
        List<LocalAnswer> answers = new ArrayList<>();
        for (int i = 1; i <= 12; i++) {
            String p = String.format("NPI.%02d", i);
            if (i == 1) {
                answers.add(choice(p + ".A", "1"));
                answers.add(choice(p + ".B", "2"));
                answers.add(choice(p + ".C", "3"));
                answers.add(choice(p + ".D", "4"));
            } else if (i == 2) {
                answers.add(choice(p + ".A", "1"));
                answers.add(choice(p + ".B", "4"));
                answers.add(choice(p + ".C", "1"));
                answers.add(choice(p + ".D", "5"));
            } else {
                answers.add(choice(p + ".A", "0"));
            }
        }
        Map<String, UnifiedResultRow> rows = build("H10-NPI", answers);
        assertThat(rows.get("symptoms[q1].present").valueJson()).isEqualTo("\"1\"");
        assertThat(rows.get("symptoms[q1].frequency").valueJson()).isEqualTo("2");
        assertThat(rows.get("symptoms[q1].severity").valueJson()).isEqualTo("3");
        assertThat(rows.get("symptoms[q1].product").valueJson()).isEqualTo("6");
        assertThat(rows.get("symptoms[q2].product").valueJson()).isEqualTo("4");
        assertThat(rows).doesNotContainKey("symptoms[q3].product");
        assertThat(rows.get("symptom_total").valueJson()).isEqualTo("10");
        assertThat(rows.get("distress_total").valueJson()).isEqualTo("9");

        List<LocalAnswer> partial = new ArrayList<>(answers);
        replace(partial, choice("NPI.01.D", "3"));
        partial.removeIf(a -> a.itemCode().equals("NPI.02.D"));
        Map<String, UnifiedResultRow> partialRows = build("H10-NPI", partial);
        assertThat(partialRows.get("symptom_total").valueJson()).isEqualTo("10");
        assertThat(partialRows).doesNotContainKey("distress_total");

        assertInvalid(() -> build("H10-NPI", choice("NPI.01.A", "2")));
    }

    @Test
    void essMapsSituations() {
        for (int i = 1; i <= 8; i++) {
            List<LocalAnswer> answers = new ArrayList<>();
            answers.add(choice("ESS.01", "0"));
            if (i != 1) {
                answers.add(choice(String.format("ESS.%02d", i), String.valueOf(i % 4)));
            }
            Map<String, UnifiedResultRow> rows = build("H14-ESS", answers);
            assertThat(rows.get("situations[q" + i + "].response").valueJson())
                    .isEqualTo("\"" + (i == 1 ? 0 : i % 4) + "\"");
        }
        assertInvalid(() -> build("H14-ESS", choice("ESS.01", "4")));
    }

    @Test
    void scenMapsSeverityFields() {
        Map<String, UnifiedResultRow> rows = build("H16-SCEN",
                choice("SCEN.COG.1", "1"),
                choice("SCEN.COG.2", "2"),
                choice("SCEN.COG.3", "5"),
                choice("SCEN.MOOD.1", "3"));
        assertThat(rows.get("cognitive_1.severity").valueJson()).isEqualTo("\"1\"");
        assertThat(rows.get("cognitive_3.severity").valueJson()).isEqualTo("\"2\"");
        assertThat(rows.get("cognitive_4.severity").valueJson()).isEqualTo("\"5\"");
        assertThat(rows.get("emotional_1.severity").valueJson()).isEqualTo("\"3\"");
        assertInvalid(() -> build("H16-SCEN", choice("SCEN.COG.1", "6")));
    }

    @Test
    void rbdsqCountsYesOverThirteenItems() {
        List<LocalAnswer> answers = new ArrayList<>();
        int yes = 0;
        for (int i = 1; i <= 5; i++) {
            String code = i % 2 == 0 ? "Y" : "N";
            answers.add(choice(String.format("RBDSQ.%02d", i), code));
            if ("Y".equals(code)) {
                yes++;
            }
        }
        for (int j = 1; j <= 4; j++) {
            String code = j == 1 ? "Y" : "N";
            answers.add(choice("RBDSQ.06." + j, code));
            if ("Y".equals(code)) {
                yes++;
            }
        }
        for (int i = 7; i <= 10; i++) {
            String code = i == 10 ? "Y" : "N";
            answers.add(choice(String.format("RBDSQ.%02d", i), code));
            if ("Y".equals(code)) {
                yes++;
            }
        }
        Map<String, UnifiedResultRow> rows = build("H13-RBDSQ", answers);
        assertThat(rows.get("q2").valueJson()).isEqualTo("\"1\"");
        assertThat(rows.get("q1").valueJson()).isEqualTo("\"0\"");
        assertThat(rows.get("q6_1").valueJson()).isEqualTo("\"1\"");
        assertThat(rows.get("total_score").valueJson()).isEqualTo(String.valueOf(yes));

        answers.removeIf(a -> a.itemCode().equals("RBDSQ.10"));
        assertThat(build("H13-RBDSQ", answers)).doesNotContainKey("total_score");
    }

    @Test
    void psqiMapsRawFieldsAndDerivesScores() {
        List<LocalAnswer> answers = new ArrayList<>();
        answers.add(text("PSQI.01", "23:00"));
        answers.add(number("PSQI.02", "20"));
        answers.add(text("PSQI.03", "07:00"));
        answers.add(number("PSQI.04", "6.5"));
        for (String letter : new String[]{"A", "B", "C", "D", "E", "F", "G", "H", "I", "J"}) {
            answers.add(choice("PSQI.05" + letter, "1"));
        }
        answers.add(choice("PSQI.06", "3"));
        answers.add(choice("PSQI.07", "1"));
        answers.add(choice("PSQI.08", "2"));
        answers.add(choice("PSQI.09", "2"));
        answers.add(choice("PSQI.10", "1"));
        answers.add(choice("PSQI.10A", "2"));
        Map<String, UnifiedResultRow> rows = build("H12-PSQI", answers);
        assertThat(rows.get("q1").valueJson()).isEqualTo("\"23:00\"");
        assertThat(rows.get("q1").valueType()).isEqualTo("time");
        assertThat(rows.get("q2").valueJson()).isEqualTo("20");
        assertThat(rows.get("q3").valueJson()).isEqualTo("\"07:00\"");
        assertThat(rows.get("q4").valueJson()).isEqualTo("23400");
        assertThat(rows.get("q4").valueType()).isEqualTo("duration");
        assertThat(rows.get("q5a").valueJson()).isEqualTo("\"1\"");
        assertThat(rows.get("q10").valueJson()).isEqualTo("\"1\"");
        assertThat(rows.get("partner_a").valueJson()).isEqualTo("\"2\"");
        assertThat(rows.get("sleep_quality_score").valueJson()).isEqualTo("2");
        assertThat(rows.get("sleep_latency_score").valueJson()).isEqualTo("1");
        assertThat(rows.get("sleep_duration_score").valueJson()).isEqualTo("1");
        assertThat(rows.get("sleep_efficiency_score").valueJson()).isEqualTo("1");
        assertThat(rows.get("sleep_disturbances_score").valueJson()).isEqualTo("0");
        assertThat(rows.get("sleeping_medication_score").valueJson()).isEqualTo("0");
        assertThat(rows.get("daytime_dysfunction_score").valueJson()).isEqualTo("1");
        assertThat(rows.get("total_score").valueJson()).isEqualTo("6");
        assertThat(rows.get("total_score").purpose()).isEqualTo("rating");

        Map<String, UnifiedResultRow> partial = build("H12-PSQI",
                text("PSQI.01", "23:00"),
                choice("PSQI.06", "1"));
        assertThat(partial.get("sleep_quality_score").valueJson()).isEqualTo("0");
        assertThat(partial).doesNotContainKeys("sleep_latency_score", "total_score");

        Map<String, UnifiedResultRow> zeroHours = build("H12-PSQI",
                text("PSQI.01", "23:00"),
                text("PSQI.03", "07:00"),
                number("PSQI.04", "0"));
        assertThat(zeroHours).doesNotContainKey("sleep_efficiency_score");
        assertThat(zeroHours.get("sleep_duration_score").valueJson()).isEqualTo("3");

        Map<String, UnifiedResultRow> naRows = build("H12-PSQI", choice("PSQI.06", "1"), na("PSQI.02"));
        assertThat(naRows.get("q2").answerState()).isEqualTo("na");
        assertInvalid(() -> build("H12-PSQI", text("PSQI.01", "25:00")));
    }

    @Test
    void mocaMapsComponentsAndDerivesTotal() {
        List<LocalAnswer> answers = new ArrayList<>();
        answers.add(choice("MOCA.EXEC.1", "1"));
        answers.add(options("MOCA.IR.01", "T1"));
        answers.add(options("MOCA.IR.02", "T2"));
        answers.add(options("MOCA.IR.03", "T1", "T2"));
        answers.add(options("MOCA.IR.04"));
        answers.add(options("MOCA.IR.05", "T2"));
        answers.add(number("MOCA.VF.N", "14"));
        String[] or = {"1", "1", "0", "0", "0", "0"};
        for (int i = 1; i <= 6; i++) {
            answers.add(choice("MOCA.OR." + i, or[i - 1]));
        }
        answers.add(number("MOCA.CALC.N", "3"));
        String[] abs = {"1", "0", "1"};
        for (int i = 1; i <= 3; i++) {
            answers.add(choice("MOCA.ABS." + i, abs[i - 1]));
        }
        String[] dr = {"1", "0", "1", "0", "0"};
        for (int i = 1; i <= 5; i++) {
            answers.add(choice(String.format("MOCA.DR.%02d", i), dr[i - 1]));
        }
        answers.add(number("MOCA.VS.N", "9"));
        for (int i = 1; i <= 4; i++) {
            answers.add(choice("MOCA.NAM." + i, "1"));
        }
        answers.add(number("MOCA.ATT.1", "1"));
        answers.add(number("MOCA.ATT.2", "2"));
        answers.add(text("MOCA.TIME.START", "09:00"));
        answers.add(text("MOCA.TIME.END", "09:10"));

        Map<String, UnifiedResultRow> rows = build("H15-MOCA", answers);
        assertThat(rows.get("executive_score").valueJson()).isEqualTo("1");
        assertThat(rows.get("immediate[immediate_1].words").valueJson()).isEqualTo("[\"1\",\"3\"]");
        assertThat(rows.get("immediate[immediate_2].words").valueJson()).isEqualTo("[\"2\",\"3\",\"5\"]");
        assertThat(rows.get("fruit_count").valueJson()).isEqualTo("14");
        assertThat(rows.get("fluency_score").valueJson()).isEqualTo("2");
        assertThat(rows.get("orientation_correct").valueJson()).isEqualTo("[\"time\",\"weekday\"]");
        assertThat(rows.get("orientation_score").valueJson()).isEqualTo("2");
        assertThat(rows.get("calculation_score").valueJson()).isEqualTo("3");
        assertThat(rows.get("abstraction_correct").valueJson())
                .isEqualTo("[\"transport\",\"direction\"]");
        assertThat(rows.get("abstraction_score").valueJson()).isEqualTo("2");
        assertThat(rows.get("recall.free").valueJson()).isEqualTo("[\"1\",\"3\"]");
        assertThat(rows.get("delayed_score").valueJson()).isEqualTo("2");
        assertThat(rows.get("visual_count").valueJson()).isEqualTo("9");
        assertThat(rows.get("visual_score").valueJson()).isEqualTo("3");
        assertThat(rows.get("naming_correct").valueJson())
                .isEqualTo("[\"zebra\",\"peacock\",\"tiger\",\"butterfly\"]");
        assertThat(rows.get("naming_score").valueJson()).isEqualTo("4");
        assertThat(rows.get("attention_white_errors").valueJson()).isEqualTo("1");
        assertThat(rows.get("attention_white_score").valueJson()).isEqualTo("1");
        assertThat(rows.get("attention_black_errors").valueJson()).isEqualTo("2");
        assertThat(rows.get("attention_black_score").valueJson()).isEqualTo("2");
        assertThat(rows.get("timing.started_at").valueJson()).isEqualTo("\"09:00\"");
        assertThat(rows.get("timing.ended_at").valueJson()).isEqualTo("\"09:10\"");
        assertThat(rows.get("timing.elapsed").valueJson()).isEqualTo("600");
        assertThat(rows.get("total_score").valueJson()).isEqualTo("22");

        List<LocalAnswer> naOrientation = new ArrayList<>(answers);
        replace(naOrientation, na("MOCA.OR.2"));
        Map<String, UnifiedResultRow> naRows = build("H15-MOCA", naOrientation);
        assertThat(naRows.get("orientation_correct").answerState()).isEqualTo("na");
        assertThat(naRows).doesNotContainKeys("orientation_score", "total_score");

        assertInvalid(() -> build("H15-MOCA", options("MOCA.IR.01", "T3")));
        assertInvalid(() -> build("H15-MOCA", choice("MOCA.EXEC.1", "2")));
        assertInvalid(() -> build("H15-MOCA", text("MOCA.TIME.START", "9:00")));
    }

    @Test
    void lmemMapsRecalledChoicesAndScores() {
        List<LocalAnswer> answers = new ArrayList<>();
        for (int i = 1; i <= 25; i++) {
            answers.add(choice(String.format("LMEM.I.%02d", i), i <= 3 ? "Y" : "N"));
        }
        Map<String, UnifiedResultRow> rows = build("LMEM", answers);
        assertThat(rows.get("immediate_story").valueJson())
                .isEqualTo("[\"six\",\"monday\",\"evening\"]");
        assertThat(rows.get("immediate_story_score").valueJson()).isEqualTo("3");
        assertThat(rows).doesNotContainKeys("immediate_theme", "immediate_theme_score",
                "delayed_story", "delayed_result");

        List<LocalAnswer> withNa = new ArrayList<>(answers);
        replace(withNa, na("LMEM.I.05"));
        Map<String, UnifiedResultRow> naRows = build("LMEM", withNa);
        assertThat(naRows.get("immediate_story").answerState()).isEqualTo("na");
        assertThat(naRows).doesNotContainKey("immediate_story_score");

        assertInvalid(() -> build("LMEM", choice("LMEM.I.01", "X")));
    }

    @Test
    void scdFMapsTextSkipsBlankAndMarksNa() {
        Map<String, UnifiedResultRow> rows = build("SCD-F",
                text("SCD.F1", "记忆下降半年"),
                text("SCD.F2", "高血压病史"),
                text("SCD.F3", "   "),
                na("SCD.F4"));
        assertThat(rows.get("chief_complaint").valueJson()).isEqualTo("\"记忆下降半年\"");
        assertThat(rows.get("chief_complaint").purpose()).isEqualTo("response");
        assertThat(rows).doesNotContainKey("cognitive_manifestations");
        assertThat(rows.get("bpsd").answerState()).isEqualTo("na");
        assertInvalid(() -> build("SCD-F", number("SCD.F1", "1")));
    }

    @Test
    void scdGMapsNotCheckedToMissingState() {
        Map<String, UnifiedResultRow> rows = build("SCD-G",
                choice("SCD.G1", "1"),
                choice("SCD.G2", "3"),
                choice("SCD.G3", "2"));
        assertThat(rows.get("g1").valueJson()).isEqualTo("\"1\"");
        assertThat(rows.get("g2").answerState()).isEqualTo("not_checked");
        assertThat(rows.get("g2").valueJson()).isNull();
        assertThat(rows.get("g2").optionCode()).isEqualTo("3");
        assertThat(rows.get("g3").valueJson()).isEqualTo("\"2\"");
        assertInvalid(() -> build("SCD-G", choice("SCD.G1", "4")));
    }

    @Test
    void dictionaryParsesFieldLevels() {
        UnifiedField duration = dictionary.field("psqi", "sleep_duration_score");
        assertThat(duration.levels()).hasSize(4);
        assertThat(duration.levels().get(0).code()).isEqualTo("0");
        assertThat(duration.levels().get(3).label()).isEqualTo("不足 5 小时");
        assertThat(dictionary.field("hama14", "score_01").levels()).hasSize(5);
        assertThat(dictionary.field("psqi", "q1").levels()).isEmpty();
        assertThat(dictionary.field("psqi", "total_score").levels()).isEmpty();
    }

    private Map<String, UnifiedResultRow> build(String scaleCode, LocalAnswer... answers) {
        return build(scaleCode, List.of(answers));
    }

    private Map<String, UnifiedResultRow> build(String scaleCode, List<LocalAnswer> answers) {
        Optional<UnifiedResultPayload> payload = UnifiedResultBuilder.build(scaleCode, answers, dictionary);
        assertThat(payload).isPresent();
        assertThat(payload.get().scaleCode()).isNotBlank();
        return payload.get().rows().stream()
                .collect(Collectors.toMap(UnifiedResultRow::fieldCode, r -> r));
    }

    private static LocalAnswer choice(String itemCode, String optionCode) {
        return new LocalAnswer(itemCode, new TextNode(optionCode), optionCode, false);
    }

    private static LocalAnswer text(String itemCode, String value) {
        return new LocalAnswer(itemCode, new TextNode(value), null, false);
    }

    private static LocalAnswer number(String itemCode, String value) {
        return new LocalAnswer(itemCode, NF.numberNode(new BigDecimal(value)), null, false);
    }

    private static LocalAnswer options(String itemCode, String... codes) {
        ArrayNode array = NF.arrayNode();
        for (String code : codes) {
            array.add(code);
        }
        return new LocalAnswer(itemCode, array, null, false);
    }

    private static LocalAnswer na(String itemCode) {
        return new LocalAnswer(itemCode, null, null, true);
    }

    private static void assertInvalid(org.assertj.core.api.ThrowableAssert.ThrowingCallable call) {
        assertThatThrownBy(call)
                .isInstanceOfSatisfying(BusinessException.class,
                        e -> assertThat(e.getCode()).isEqualTo(UnifiedResultBuilder.INVALID_CODE));
    }

    private static String avltRecogLocal(int index) {
        return new String[]{
                "大衣", "司机", "海棠", "士兵", "长裤", "手套", "玉兰", "百合", "木工", "头巾", "律师", "腊梅",
                "纽扣", "西装", "耳环", "杜鹃", "牡丹", "荷花", "军人", "主任", "衬衫", "皮鞋", "校长", "玉米"}[index];
    }

    private static List<String> avltTargets() {
        return List.of("大衣", "司机", "海棠", "士兵", "长裤", "手套", "玉兰", "百合", "木工", "头巾", "律师", "腊梅");
    }

    private static final String[] BNT_CARDS = {
            "02", "03", "06", "08", "09", "12", "14", "15", "16", "17",
            "21", "22", "24", "25", "30", "31", "33", "36", "37", "38",
            "42", "43", "46", "47", "50", "52", "54", "57", "59", "60"};

    private static List<LocalAnswer> bntAll(String nam, String cue, String cho) {
        List<LocalAnswer> list = new ArrayList<>();
        for (String card : BNT_CARDS) {
            list.add(choice("BNT." + card + ".NAM", nam));
            list.add(choice("BNT." + card + ".CUE", cue));
            list.add(choice("BNT." + card + ".CHO", cho));
        }
        return list;
    }

    private static void replace(List<LocalAnswer> answers, LocalAnswer... replacements) {
        for (LocalAnswer r : replacements) {
            answers.removeIf(a -> a.itemCode().equals(r.itemCode()));
            answers.add(r);
        }
    }
}
