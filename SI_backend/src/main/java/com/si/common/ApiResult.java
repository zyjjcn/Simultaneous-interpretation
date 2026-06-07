package com.si.common;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 统一 API 响应封装
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class ApiResult<T> {

    private int code;
    private String message;
    private T data;
    private long timestamp;

    // ========== 成功响应 ==========

    public static <T> ApiResult<T> success(T data) {
        return new ApiResult<>(200, "success", data, System.currentTimeMillis());
    }

    public static <T> ApiResult<T> success() {
        return new ApiResult<>(200, "success", null, System.currentTimeMillis());
    }

    public static <T> ApiResult<T> success(String message, T data) {
        return new ApiResult<>(200, message, data, System.currentTimeMillis());
    }

    // ========== 失败响应 ==========

    public static <T> ApiResult<T> error(int code, String message) {
        return new ApiResult<>(code, message, null, System.currentTimeMillis());
    }

    public static <T> ApiResult<T> error(String message) {
        return new ApiResult<>(500, message, null, System.currentTimeMillis());
    }

    // ========== 常用错误码 ==========

    public static <T> ApiResult<T> badRequest(String message) {
        return new ApiResult<>(400, message, null, System.currentTimeMillis());
    }

    public static <T> ApiResult<T> unauthorized(String message) {
        return new ApiResult<>(401, message != null ? message : "未授权", null, System.currentTimeMillis());
    }

    public static <T> ApiResult<T> forbidden(String message) {
        return new ApiResult<>(403, message != null ? message : "禁止访问", null, System.currentTimeMillis());
    }

    public static <T> ApiResult<T> notFound(String message) {
        return new ApiResult<>(404, message != null ? message : "资源不存在", null, System.currentTimeMillis());
    }

    public static <T> ApiResult<T> tooManyRequests(String message) {
        return new ApiResult<>(429, message != null ? message : "请求过于频繁，请稍后重试", null, System.currentTimeMillis());
    }

    public static <T> ApiResult<T> serverError(String message) {
        return new ApiResult<>(500, message != null ? message : "服务器内部错误", null, System.currentTimeMillis());
    }
}