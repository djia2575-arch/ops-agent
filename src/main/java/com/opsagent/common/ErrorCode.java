package com.opsagent.common;

/**
 * 业务错误码（阿里规范：错误码统一枚举管理，禁止魔法值散落各处）。
 *
 * @author ops-agent
 */
public enum ErrorCode {

    /** 成功 */
    SUCCESS(0, "success"),
    /** 参数不合法 */
    PARAM_INVALID(40001, "参数不合法"),
    /** 资源不存在 */
    NOT_FOUND(40401, "资源不存在"),
    /** 系统内部错误 */
    SYSTEM_ERROR(50001, "系统内部错误");

    private final int code;
    private final String message;

    ErrorCode(int code, String message) {
        this.code = code;
        this.message = message;
    }

    public int getCode() {
        return code;
    }

    public String getMessage() {
        return message;
    }
}
