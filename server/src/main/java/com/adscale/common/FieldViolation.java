package com.adscale.common;

/**
 * 字段级校验错误，供前端定位到具体输入框。
 */
public record FieldViolation(String field, String message) {
}
