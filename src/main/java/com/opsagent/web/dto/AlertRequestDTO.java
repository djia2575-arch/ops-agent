package com.opsagent.web.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * 告警接入请求 DTO（阿里规范：接口入参用 DTO + 参数校验注解）。
 *
 * @param service 服务名
 * @param symptom 告警现象描述
 * @author ops-agent
 */
public record AlertRequestDTO(
        @NotBlank(message = "不能为空") @Size(max = 128, message = "长度不能超过128") String service,
        @NotBlank(message = "不能为空") @Size(max = 512, message = "长度不能超过512") String symptom) {
}
