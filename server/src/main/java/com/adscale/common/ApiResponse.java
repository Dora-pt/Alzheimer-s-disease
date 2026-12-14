package com.adscale.common;

import org.slf4j.MDC;

import java.util.List;

/**
 * 统一响应信封（编码规范 v1.1 §7.3）。
 * 成功：{"code":"OK","message":"ok","data":...,"traceId":"..."}
 * 失败：{"code":"<STABLE_CODE>","message":"...","traceId":"...","fieldErrors":[{"field":"...","message":"..."}]}
 */
public class ApiResponse<T> {

    public static final String OK = "OK";

    private String code;
    private String message;
    private T data;
    private String traceId;
    private List<FieldViolation> fieldErrors;

    public static <T> ApiResponse<T> ok(T data) {
        ApiResponse<T> r = new ApiResponse<>();
        r.code = OK;
        r.message = "ok";
        r.data = data;
        r.traceId = MDC.get(TraceIdFilter.TRACE_ID);
        return r;
    }

    public static <T> ApiResponse<T> error(String code, String message) {
        return error(code, message, List.of());
    }

    public static <T> ApiResponse<T> error(String code, String message, List<FieldViolation> fieldErrors) {
        ApiResponse<T> r = new ApiResponse<>();
        r.code = code;
        r.message = message;
        r.traceId = MDC.get(TraceIdFilter.TRACE_ID);
        r.fieldErrors = fieldErrors == null ? List.of() : fieldErrors;
        return r;
    }

    /** 失败信封且需携带业务数据（如 409 冲突返回 currentVersion）。 */
    public static <T> ApiResponse<T> errorWithData(String code, String message, T data) {
        ApiResponse<T> r = new ApiResponse<>();
        r.code = code;
        r.message = message;
        r.data = data;
        r.traceId = MDC.get(TraceIdFilter.TRACE_ID);
        r.fieldErrors = List.of();
        return r;
    }

    public String getCode() {
        return code;
    }

    public String getMessage() {
        return message;
    }

    public T getData() {
        return data;
    }

    public String getTraceId() {
        return traceId;
    }

    public List<FieldViolation> getFieldErrors() {
        return fieldErrors;
    }
}
