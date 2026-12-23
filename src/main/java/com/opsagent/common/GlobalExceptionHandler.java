package com.opsagent.common;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestControllerAdvice;

/**
 * 全局异常处理（阿里规范：异常统一处理、日志分级，禁止把堆栈抛给前端）。
 *
 * @author ops-agent
 */
@RestControllerAdvice
public class GlobalExceptionHandler {

    private static final Logger LOGGER = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    /** 参数校验失败：400 + 具体字段提示。 */
    @ExceptionHandler(MethodArgumentNotValidException.class)
    @ResponseStatus(HttpStatus.BAD_REQUEST)
    public Result<Void> handleValidation(MethodArgumentNotValidException ex) {
        String message = ex.getBindingResult().getFieldErrors().stream()
                .map(e -> e.getField() + " " + e.getDefaultMessage())
                .reduce((a, b) -> a + "；" + b).orElse(ErrorCode.PARAM_INVALID.getMessage());
        LOGGER.warn("参数校验失败：{}", message);
        return Result.fail(ErrorCode.PARAM_INVALID, message);
    }

    /** 业务异常：按错误码返回。 */
    @ExceptionHandler(BizException.class)
    public Result<Void> handleBiz(BizException ex) {
        LOGGER.warn("业务异常：code={}, message={}", ex.getErrorCode().getCode(), ex.getMessage());
        return Result.fail(ex.getErrorCode(), ex.getMessage());
    }

    /** 参数不合法（服务层校验）。 */
    @ExceptionHandler(IllegalArgumentException.class)
    @ResponseStatus(HttpStatus.BAD_REQUEST)
    public Result<Void> handleIllegalArgument(IllegalArgumentException ex) {
        LOGGER.warn("参数不合法：{}", ex.getMessage());
        return Result.fail(ErrorCode.PARAM_INVALID, ex.getMessage());
    }

    /** 兜底异常：记录完整堆栈，对外只返回系统错误。 */
    @ExceptionHandler(Exception.class)
    @ResponseStatus(HttpStatus.INTERNAL_SERVER_ERROR)
    public Result<Void> handleUnknown(Exception ex) {
        LOGGER.error("系统内部错误", ex);
        return Result.fail(ErrorCode.SYSTEM_ERROR);
    }
}
