package com.adscale.controller;

import com.adscale.common.ApiResponse;
import com.adscale.common.BusinessException;
import com.adscale.dto.UnifiedMergeResult;
import com.adscale.security.SecurityUtils;
import com.adscale.unified.UnifiedExportService;
import com.adscale.unified.UnifiedMergeService;
import com.adscale.unified.UnifiedStatsService;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.util.StringUtils;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.nio.charset.StandardCharsets;
import java.time.LocalDate;

@RestController
@RequestMapping("/api/v1/unified-results")
@RequiredArgsConstructor
public class UnifiedResultController {

    private final UnifiedExportService exportService;
    private final UnifiedMergeService mergeService;
    private final UnifiedStatsService statsService;

    @GetMapping("/export")
    public ResponseEntity<byte[]> export(
            @RequestParam(required = false) String scaleCode,
            @RequestParam(required = false) String hospital,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate dateFrom,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate dateTo) {
        return csvResponse(exportService.exportCsv(scaleCode, hospital, dateFrom, dateTo),
                "unified-results.csv");
    }

    @GetMapping("/export/fields")
    public ResponseEntity<byte[]> exportFields(@RequestParam(required = false) String scaleCode) {
        return csvResponse(exportService.exportFieldsCsv(scaleCode), "unified-result-fields.csv");
    }

    @PostMapping(value = "/import", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ApiResponse<UnifiedMergeResult> importCsv(@RequestPart("file") MultipartFile file) {
        if (!SecurityUtils.hasRole("ADMIN")) {
            throw BusinessException.accessDenied();
        }
        return ApiResponse.ok(mergeService.importCsv(file));
    }

    @GetMapping("/stats")
    public ApiResponse<Object> stats(
            @RequestParam(required = false) String scaleCode,
            @RequestParam(required = false) String hospital,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate dateFrom,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate dateTo) {
        if (StringUtils.hasText(scaleCode)) {
            return ApiResponse.ok(statsService.scaleStats(scaleCode, hospital, dateFrom, dateTo));
        }
        return ApiResponse.ok(statsService.overview(hospital, dateFrom, dateTo));
    }

    private static ResponseEntity<byte[]> csvResponse(byte[] body, String filename) {
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(new MediaType("text", "csv", StandardCharsets.UTF_8));
        headers.setContentDisposition(ContentDisposition.attachment()
                .filename(filename, StandardCharsets.UTF_8).build());
        return new ResponseEntity<>(body, headers, HttpStatus.OK);
    }
}
