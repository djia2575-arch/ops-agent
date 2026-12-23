package com.opsagent.web.vo;

import com.opsagent.agent.OpsAgent;

import java.util.List;
import java.util.Map;

/**
 * 告警处置结果 VO。
 *
 * @author ops-agent
 */
public record AlertResultVO(String service, String symptom, String rootCause, String engine,
                            int steps, List<ConfirmationVO> pendingConfirmations,
                            List<Map<String, Object>> trace) {

    /** Agent 处置结果转 VO。 */
    public static AlertResultVO from(OpsAgent.AlertResult result) {
        return new AlertResultVO(result.service(), result.symptom(), result.rootCause(),
                result.engine(), result.steps(),
                result.pendingConfirmations().stream().map(ConfirmationVO::from).toList(),
                result.trace());
    }
}
