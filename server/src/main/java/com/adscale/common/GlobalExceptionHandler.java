package com.adscale.common;

import jakarta.validation.ConstraintViolationException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.DisabledException;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingRequestHeaderException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

import java.util.List;

/**
 * 全局异常出口：统一信封 + 稳定字符串错误码，HTTP 状态表达结果类别。
 * 生产响应不得包含堆栈、SQL、内部路径与异常消息原文（编码规范 §7.3）。
 */
@RestControllerAdvice
public class GlobalExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    @ExceptionHandler({BadCredentialsException.class, UsernameNotFoundException.class, DisabledException.class})
    @ResponseStatus(HttpStatus.UNAUTHORIZED)
    public ApiResponse<Void> handleBadCredentials(RuntimeException e) {
        // 统一文案，避免用户名枚举
        return ApiResponse.error("AUTH_BAD_CREDENTIALS", "用户名或密码错误");
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    @ResponseStatus(HttpStatus.BAD_REQUEST)
    public ApiResponse<Void> handleValidation(MethodArgumentNotValidException e) {
        List<FieldViolation> fieldErrors = e.getBindingResult().getFieldErrors().stream()
                .map(fe -> new FieldViolation(fe.getField(), messageOf(fe)))
                .toList();
        return ApiResponse.error("VALIDATION_FAILED", "参数校验失败", fieldErrors);
    }

    @ExceptionHandler(ConstraintViolationException.class)
    @ResponseStatus(HttpStatus.BAD_REQUEST)
    public ApiResponse<Void> handleConstraintViolation(ConstraintViolationException e) {
        List<FieldViolation> fieldErrors = e.getConstraintViolations().stream()
                .map(v -> new FieldViolation(v.getPropertyPath().toString(), v.getMessage()))
                .toList();
        return ApiResponse.error("VALIDATION_FAILED", "参数校验失败", fieldErrors);
    }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    @ResponseStatus(HttpStatus.BAD_REQUEST)
    public ApiResponse<Void> handleUnreadableBody(HttpMessageNotReadableException e) {
        return ApiResponse.error("BAD_REQUEST_BODY", "请求体格式错误");
    }

    @ExceptionHandler(MissingRequestHeaderException.class)
    @ResponseStatus(HttpStatus.BAD_REQUEST)
    public ApiResponse<Void> handleMissingHeader(MissingRequestHeaderException e) {
        return ApiResponse.error("VALIDATION_FAILED", "缺少必要请求头",
                List.of(new FieldViolation(e.getHeaderName(), "请求头不能为空")));
    }

    @ExceptionHandler(MethodArgumentTypeMismatchException.class)
    @ResponseStatus(HttpStatus.BAD_REQUEST)
    public ApiResponse<Void> handleTypeMismatch(MethodArgumentTypeMismatchException e) {
        return ApiResponse.error("VALIDATION_FAILED", "参数类型错误",
                List.of(new FieldViolation(e.getName(), "参数类型不合法")));
    }

    @ExceptionHandler(org.springframework.web.multipart.MaxUploadSizeExceededException.class)
    @ResponseStatus(HttpStatus.BAD_REQUEST)
    public ApiResponse<Void> handleUploadTooLarge(org.springframework.web.multipart.MaxUploadSizeExceededException e) {
        return ApiResponse.error("FILE_TOO_LARGE", "上传文件超过大小限制");
    }

    @ExceptionHandler(org.springframework.web.multipart.support.MissingServletRequestPartException.class)
    @ResponseStatus(HttpStatus.BAD_REQUEST)
    public ApiResponse<Void> handleMissingPart(
            org.springframework.web.multipart.support.MissingServletRequestPartException e) {
        return ApiResponse.error("VALIDATION_FAILED", "缺少上传文件",
                List.of(new FieldViolation(e.getRequestPartName(), "文件不能为空")));
    }

    @ExceptionHandler(AccessDeniedException.class)
    @ResponseStatus(HttpStatus.FORBIDDEN)
    public ApiResponse<Void> handleAccessDenied(AccessDeniedException e) {
        return ApiResponse.error("ACCESS_DENIED", "无权访问该资源");
    }

    @ExceptionHandler(BusinessException.class)
    public ResponseEntity<ApiResponse<Object>> handleBusiness(BusinessException e) {
        ApiResponse<Object> body = e.getData() != null
                ? ApiResponse.errorWithData(e.getCode(), e.getMessage(), e.getData())
                : ApiResponse.error(e.getCode(), e.getMessage(), e.getFieldErrors());
        return ResponseEntity.status(e.getStatus()).body(body);
    }

    @ExceptionHandler(Exception.class)
    @ResponseStatus(HttpStatus.INTERNAL_SERVER_ERROR)
    public ApiResponse<Void> handleOther(Exception e) {
        // 堆栈只进日志（带 traceId），不进响应体
        log.error("unhandled exception", e);
        return ApiResponse.error("INTERNAL_ERROR", "系统异常，请稍后重试");
    }

    private static String messageOf(FieldError fe) {
        return fe.getDefaultMessage() == null ? "参数不合法" : fe.getDefaultMessage();
    }
}
