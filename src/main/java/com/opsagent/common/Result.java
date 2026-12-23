package com.opsagent.common;

/**
 * 统一返回体：所有 REST 接口返回 {code, message, data}。
 *
 * @param <T> 数据类型
 * @author ops-agent
 */
public record Result<T>(int code, String message, T data) {

    /** 成功返回。 */
    public static <T> Result<T> success(T data) {
        return new Result<>(ErrorCode.SUCCESS.getCode(), ErrorCode.SUCCESS.getMessage(), data);
    }

    /** 失败返回（业务错误码）。 */
    public static <T> Result<T> fail(ErrorCode errorCode) {
        return new Result<>(errorCode.getCode(), errorCode.getMessage(), null);
    }

    /** 失败返回（自定义提示）。 */
    public static <T> Result<T> fail(ErrorCode errorCode, String message) {
        return new Result<>(errorCode.getCode(), message, null);
    }
}
