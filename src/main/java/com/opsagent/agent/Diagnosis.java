package com.opsagent.agent;

import java.util.List;

/** 根因诊断结果：根因 + 处置计划（写工具步骤）。 */
public record Diagnosis(String rootCause, List<PlanStep> plan) {
    public record PlanStep(String tool, String service) {}
}
