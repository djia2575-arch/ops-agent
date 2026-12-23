package com.opsagent.web.vo;

import com.opsagent.agent.ConfirmationQueue;

/**
 * 人工确认项 VO（阿里规范：接口出参用 VO，不直接暴露内部对象）。
 *
 * @author ops-agent
 */
public record ConfirmationVO(long id, String tool, String service, String reason,
                             String status, String result) {

    /** 内部确认项转 VO。 */
    public static ConfirmationVO from(ConfirmationQueue.Item item) {
        return new ConfirmationVO(item.getId(), item.getTool(), item.getService(),
                item.getReason(), item.getStatus(), item.getResult());
    }
}
