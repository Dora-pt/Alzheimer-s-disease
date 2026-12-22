package com.adscale.unified;

import com.adscale.common.BusinessException;
import com.adscale.service.AuditService;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;

class UnifiedMergeServiceTest {

    private final ObjectMapper mapper = new ObjectMapper();
    private UnifiedMergeService service;

    @BeforeEach
    void setUp() {
        service = new UnifiedMergeService(mock(JdbcTemplate.class), mock(AuditService.class),
                new UnifiedDictionary(), mapper);
    }

    private static String header() {
        return String.join(",", UnifiedExportService.MERGE_COLUMNS);
    }

    private static String row(String hospital, String response, String patient, String scale, String date,
                              String revision, String field, String occurrence, String purpose, String type,
                              String valueJson, String state, String optionCode) {
        return String.join(",",
                UnifiedExportService.csvCell(hospital),
                UnifiedExportService.csvCell(response),
                UnifiedExportService.csvCell(patient),
                UnifiedExportService.csvCell(scale),
                UnifiedExportService.csvCell(date),
                UnifiedExportService.csvCell(revision),
                UnifiedExportService.csvCell(field),
                UnifiedExportService.csvCell(occurrence),
                UnifiedExportService.csvCell(purpose),
                UnifiedExportService.csvCell(type),
                UnifiedExportService.csvCell(valueJson),
                UnifiedExportService.csvCell(state),
                UnifiedExportService.csvCell(optionCode));
    }

    private static String choiceRow(String field, String optionJson) {
        return row("DEMO", "resp-1", "S001", "adas_cog", "2026-12-01", "1",
                field, "default", "response", "choice", optionJson, "answered", "");
    }

    private static String numberRow(String field, String value) {
        return row("DEMO", "resp-1", "S001", "adas_cog", "2026-12-01", "1",
                field, "default", "rating", "number", value, "answered", "");
    }

    private String textRow(String field, String valueJson) {
        return row("DEMO", "resp-3", "S002", "present_illness", "2026-12-01", "1",
                field, "default", "response", "text", valueJson, "answered", "");
    }

    private static String csv(String... lines) {
        return "﻿" + String.join("\r\n", lines) + "\r\n";
    }

    private void assertInvalid(String content) {
        assertThatThrownBy(() -> service.parseGroups(content))
                .isInstanceOfSatisfying(BusinessException.class, e -> {
                    assertThat(e.getCode()).isEqualTo(UnifiedMergeService.INVALID_CODE);
                    assertThat(e.getMessage()).isNotBlank();
                });
    }

    @Test
    void parsesValidGroupsWithQuotedValues() throws Exception {
        String text = mapper.writeValueAsString("主诉,带\"引号\"\n第二行");
        String content = csv(
                header(),
                choiceRow("q1_r1[w01].recalled", "\"1\""),
                numberRow("q8_score", "3"),
                textRow("chief_complaint", text),
                row("DEMO", "resp-2", "S001", "exam_diagnosis", "2026-12-01", "1",
                        "g2", "default", "clinical", "choice", "", "not_checked", "3"));
        List<UnifiedMergeService.ResponseGroup> groups = service.parseGroups(content);
        assertThat(groups).hasSize(3);
        UnifiedMergeService.ResponseGroup adas = groups.stream()
                .filter(g -> g.responseId.equals("resp-1")).findFirst().orElseThrow();
        assertThat(adas.hospitalId).isEqualTo("DEMO");
        assertThat(adas.patientId).isEqualTo("S001");
        assertThat(adas.scaleCode).isEqualTo("adas_cog");
        assertThat(adas.revision).isEqualTo(1L);
        assertThat(adas.rows).hasSize(2);
        UnifiedMergeService.MergedRow q1 = adas.rows.get("q1_r1[w01].recalled	default");
        assertThat(q1.valueJson()).isEqualTo("\"1\"");
        assertThat(q1.optionCode()).isNull();
        assertThat(adas.rows.get("q8_score	default").valueJson()).isEqualTo("3");

        UnifiedMergeService.ResponseGroup textGroup = groups.stream()
                .filter(g -> g.responseId.equals("resp-3")).findFirst().orElseThrow();
        UnifiedMergeService.MergedRow chief = textGroup.rows.get("chief_complaint	default");
        assertThat(mapper.readTree(chief.valueJson()).asText()).isEqualTo("主诉,带\"引号\"\n第二行");

        UnifiedMergeService.ResponseGroup scd = groups.stream()
                .filter(g -> g.responseId.equals("resp-2")).findFirst().orElseThrow();
        UnifiedMergeService.MergedRow g2 = scd.rows.get("g2	default");
        assertThat(g2.answerState()).isEqualTo("not_checked");
        assertThat(g2.optionCode()).isEqualTo("3");
        assertThat(g2.valueJson()).isNull();
    }

    @Test
    void rejectsBadHeader() {
        assertInvalid(header().replace(",option_code", ""));
        assertInvalid(header() + ",extra\n");
        assertInvalid(header() + "\r\n");
    }

    @Test
    void rejectsUnknownOrDuplicateFields() {
        assertInvalid(csv(header(), row("DEMO", "resp-1", "S001", "no_such_scale", "2026-12-01", "1",
                "q8_score", "default", "rating", "number", "1", "answered", "")));
        assertInvalid(csv(header(), row("DEMO", "resp-1", "S001", "adas_cog", "2026-12-01", "1",
                "no_such_field", "default", "rating", "number", "1", "answered", "")));
        assertInvalid(csv(header(), numberRow("q8_score", "1"), numberRow("q8_score", "2")));
    }

    @Test
    void rejectsInconsistentMetadataWithinResponse() {
        String otherPatient = row("DEMO", "resp-1", "S002", "adas_cog", "2026-12-01", "1",
                "q8_score", "default", "rating", "number", "1", "answered", "");
        assertInvalid(csv(header(), numberRow("q8_score", "1"), otherPatient));
        String otherRevision = row("DEMO", "resp-1", "S001", "adas_cog", "2026-12-01", "2",
                "q8_score", "default", "rating", "number", "1", "answered", "");
        assertInvalid(csv(header(), numberRow("q8_score", "1"), otherRevision));
    }

    @Test
    void rejectsInvalidRowValues() {
        assertInvalid(csv(header(), numberRow("q8_score", "6")));
        assertInvalid(csv(header(), numberRow("q8_score", "1.5")));
        assertInvalid(csv(header(), choiceRow("q1_r1[w01].recalled", "\"2\"")));
        assertInvalid(csv(header(), choiceRow("q1_r1[w01].recalled", "1")));
        assertInvalid(csv(header(), choiceRow("q1_r1[w01].recalled", "\"1\"").replace(",answered,", ",answered,1")));
        assertInvalid(csv(header(), row("DEMO", "resp-1", "S001", "adas_cog", "2026-12-01", "1",
                "q8_score", "default", "rating", "number", "", "answered", "")));
        assertInvalid(csv(header(), row("DEMO", "resp-1", "S001", "adas_cog", "2026-12-01", "1",
                "q8_score", "default", "rating", "number", "1", "na", "")));
        assertInvalid(csv(header(), row("DEMO", "resp-1", "S001", "adas_cog", "2026-12-01", "1",
                "q8_score", "default", "rating", "number", "1", "bogus", "")));
        assertInvalid(csv(header(), row("DEMO", "resp-1", "S001", "adas_cog", "2026-12-01", "1",
                "q8_score", "default", "response", "number", "1", "answered", "")));
        assertInvalid(csv(header(), row("DEMO", "resp-1", "S001", "adas_cog", "2026-12-01", "1",
                "q8_score", "0", "rating", "number", "1", "answered", "")));
        assertInvalid(csv(header(), row("DEMO", "resp-1", "S001", "exam_diagnosis", "2026-13-01", "1",
                "g1", "default", "response", "choice", "\"1\"", "answered", "")));
        assertInvalid(csv(header(), row("DEMO", "resp-1", "S001", "adas_cog", "2026-12-01", "0",
                "q8_score", "default", "rating", "number", "1", "answered", "")));
        assertInvalid(csv(header(), textRow("chief_complaint", "\"\"")));
        assertInvalid(csv(header(), textRow("chief_complaint", "\"unclosed")));
        assertInvalid(csv(header(), row("", "resp-1", "S001", "adas_cog", "2026-12-01", "1",
                "q8_score", "default", "rating", "number", "1", "answered", "")));
    }

    @Test
    void csvCellQuotesAndEscapes() {
        assertThat(UnifiedExportService.csvCell(null)).isEmpty();
        assertThat(UnifiedExportService.csvCell("plain")).isEqualTo("plain");
        assertThat(UnifiedExportService.csvCell("a,b")).isEqualTo("\"a,b\"");
        assertThat(UnifiedExportService.csvCell("\"x\"")).isEqualTo("\"\"\"x\"\"\"");
        assertThat(UnifiedExportService.csvCell(" padded ")).isEqualTo("\" padded \"");
    }
}
