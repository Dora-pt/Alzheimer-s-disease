package com.adscale.controller;

import com.adscale.common.ApiResponse;
import com.adscale.dto.FillEnterRequest;
import com.adscale.dto.OperationEventRequest;
import com.adscale.dto.ResponseSaveRequest;
import com.adscale.dto.SubmitRequest;
import com.adscale.service.InviteCodeService;
import com.adscale.service.ScaleCardService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

/**
 * 填写模式：无账号，凭 X-Invite-Code 头进入；邀请码只经请求头传输，禁止入 URL。
 */
@RestController
@RequestMapping("/api/v1/fill")
@RequiredArgsConstructor
public class FillController {

    private final InviteCodeService inviteCodeService;
    private final ScaleCardService scaleCardService;

    @GetMapping("/cards/{cardNo}")
    public ResponseEntity<byte[]> card(@RequestHeader("X-Invite-Code") String code,
                                       @PathVariable String cardNo) {
        inviteCodeService.requireValid(code);
        ScaleCardService.CardFile card = scaleCardService.find(cardNo);
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType(card.contentType()))
                .cacheControl(CacheControl.noStore())
                .body(card.bytes());
    }

    @PostMapping("/enter")
    public ApiResponse<Map<String, Object>> enter(@RequestHeader("X-Invite-Code") String code,
                                                  @Valid @RequestBody FillEnterRequest req) {
        return ApiResponse.ok(inviteCodeService.fillEnter(code, req.scaleCode()));
    }

    @PutMapping("/assessments/{assessmentId}/responses")
    public ApiResponse<Map<String, Object>> save(@RequestHeader("X-Invite-Code") String code,
                                                 @PathVariable String assessmentId,
                                                 @Valid @RequestBody ResponseSaveRequest req) {
        return ApiResponse.ok(inviteCodeService.fillSave(code, assessmentId, req));
    }

    @PostMapping("/assessments/{assessmentId}/submit")
    public ApiResponse<Map<String, Object>> submit(@RequestHeader("X-Invite-Code") String code,
                                                   @PathVariable String assessmentId,
                                                   @Valid @RequestBody SubmitRequest req) {
        return ApiResponse.ok(inviteCodeService.fillSubmit(code, assessmentId, req.assessmentVersion()));
    }

    @PostMapping("/assessments/{assessmentId}/events")
    public ApiResponse<Void> events(@RequestHeader("X-Invite-Code") String code,
                                    @PathVariable String assessmentId,
                                    @Valid @RequestBody List<@Valid OperationEventRequest> events) {
        inviteCodeService.fillEvents(code, assessmentId, events);
        return ApiResponse.ok(null);
    }
}
