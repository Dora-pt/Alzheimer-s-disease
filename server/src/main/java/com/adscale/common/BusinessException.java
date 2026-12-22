package com.adscale.common;

import org.springframework.http.HttpStatus;

import java.util.List;
import java.util.Map;

/**
 * 业务异常：携带稳定字符串错误码 + HTTP 状态；由 GlobalExceptionHandler 统一转信封。
 * 错误码见《接口清单 v0.6》§0.1。
 */
public class BusinessException extends RuntimeException {

    private final HttpStatus status;
    private final String code;
    private final Object data;
    private final List<FieldViolation> fieldErrors;

    private BusinessException(HttpStatus status, String code, String message, Object data,
                              List<FieldViolation> fieldErrors) {
        super(message);
        this.status = status;
        this.code = code;
        this.data = data;
        this.fieldErrors = fieldErrors == null ? List.of() : fieldErrors;
    }

    public static BusinessException notFound(String message) {
        return new BusinessException(HttpStatus.NOT_FOUND, "NOT_FOUND", message, null, List.of());
    }

    public static BusinessException badRequest(String code, String message) {
        return new BusinessException(HttpStatus.BAD_REQUEST, code, message, null, List.of());
    }

    public static BusinessException accessDenied() {
        return new BusinessException(HttpStatus.FORBIDDEN, "ACCESS_DENIED", "无权访问该资源", null, List.of());
    }

    public static BusinessException unauthorized(String code, String message) {
        return new BusinessException(HttpStatus.UNAUTHORIZED, code, message, null, List.of());
    }

    public static BusinessException visitLocked() {
        return new BusinessException(HttpStatus.CONFLICT, "VISIT_LOCKED", "访视已锁定，禁止修改", null, List.of());
    }

    public static BusinessException inviteCodeInvalid() {
        return new BusinessException(HttpStatus.BAD_REQUEST, "INVITE_CODE_INVALID", "邀请码无效、过期或不可用", null, List.of());
    }

    public static BusinessException versionConflict(Integer currentVersion) {
        return new BusinessException(HttpStatus.CONFLICT, "ASSESSMENT_VERSION_CONFLICT",
                "量表实例已被他人更新", Map.of("currentVersion", currentVersion), List.of());
    }

    public HttpStatus getStatus() {
        return status;
    }

    public String getCode() {
        return code;
    }

    public Object getData() {
        return data;
    }

    public List<FieldViolation> getFieldErrors() {
        return fieldErrors;
    }
}
