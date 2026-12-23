package com.adscale.controller;

import com.adscale.common.ApiResponse;
import com.adscale.dto.AssessmentCreateRequest;
import com.adscale.dto.OperationEventRequest;
import com.adscale.dto.ResponseItem;
import com.adscale.dto.ResponseSaveRequest;
import com.adscale.dto.SubmitRequest;
import com.adscale.entity.Assessment;
import com.adscale.entity.ItemResponse;
import com.adscale.service.AssessmentService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/v1")
@RequiredArgsConstructor
public class AssessmentController {

    private final AssessmentService assessmentService;

    @PostMapping("/visits/{visitId}/assessments")
    public ApiResponse<Assessment> create(@PathVariable String visitId, @Valid @RequestBody AssessmentCreateRequest req) {
        return ApiResponse.ok(assessmentService.create(visitId, req));
    }

    @GetMapping("/visits/{visitId}/assessments")
    public ApiResponse<List<Assessment>> list(@PathVariable String visitId) {
        return ApiResponse.ok(assessmentService.list(visitId));
    }

    @GetMapping("/assessments/{id}")
    public ApiResponse<Assessment> get(@PathVariable String id) {
        return ApiResponse.ok(assessmentService.get(id));
    }

    @GetMapping("/assessments/{id}/responses")
    public ApiResponse<List<ItemResponse>> responses(@PathVariable String id) {
        return ApiResponse.ok(assessmentService.responses(id));
    }

    @PutMapping("/assessments/{id}/responses")
    public ApiResponse<Map<String, Object>> saveResponses(@PathVariable String id,
                                                          @Valid @RequestBody ResponseSaveRequest req) {
        return ApiResponse.ok(assessmentService.saveResponses(id, req));
    }

    @PutMapping("/assessments/{id}/responses/{itemCode}")
    public ApiResponse<Map<String, Object>> saveItem(@PathVariable String id,
                                                     @PathVariable String itemCode,
                                                     @RequestParam Integer assessmentVersion,
                                                     @Valid @RequestBody ResponseItem item) {
        return ApiResponse.ok(assessmentService.saveResponses(id,
                new ResponseSaveRequest(assessmentVersion, List.of(item))));
    }

    @PostMapping("/assessments/{id}/events")
    public ApiResponse<Void> events(@PathVariable String id,
                                    @Valid @RequestBody List<@Valid OperationEventRequest> events) {
        assessmentService.reportEvents(id, events);
        return ApiResponse.ok(null);
    }

    @PostMapping("/assessments/{id}/submit")
    public ApiResponse<Map<String, Object>> submit(@PathVariable String id,
                                                   @Valid @RequestBody SubmitRequest req) {
        return ApiResponse.ok(assessmentService.submit(id, req.assessmentVersion()));
    }

    @PostMapping("/assessments/{id}/return-for-supplement")
    public ApiResponse<Map<String, Object>> returnForSupplement(@PathVariable String id,
                                                                @Valid @RequestBody SubmitRequest req) {
        return ApiResponse.ok(assessmentService.returnForSupplement(id, req.assessmentVersion()));
    }

    @PostMapping("/assessments/{id}/reopen")
    public ApiResponse<Map<String, Object>> reopen(@PathVariable String id,
                                                   @Valid @RequestBody SubmitRequest req) {
        return ApiResponse.ok(assessmentService.reopen(id, req.assessmentVersion()));
    }

    @PostMapping("/assessments/{id}/lock")
    public ApiResponse<Assessment> lock(@PathVariable String id) {
        return ApiResponse.ok(assessmentService.lock(id));
    }

    @DeleteMapping("/assessments/{id}")
    public ApiResponse<Void> delete(@PathVariable String id) {
        assessmentService.delete(id);
        return ApiResponse.ok(null);
    }
}
