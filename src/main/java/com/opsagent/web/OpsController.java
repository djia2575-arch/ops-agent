package com.opsagent.web;

import com.opsagent.agent.ConfirmationQueue;
import com.opsagent.agent.OpsAgent;
import com.opsagent.common.BizException;
import com.opsagent.common.ErrorCode;
import com.opsagent.common.Result;
import com.opsagent.web.dto.AlertRequestDTO;
import com.opsagent.web.vo.AlertResultVO;
import com.opsagent.web.vo.ConfirmationVO;
import jakarta.validation.Valid;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * 运维助手 REST 接口（分层：Controller 只做参数校验与 VO 转换，业务在 Agent 层）。
 *
 * @author ops-agent
 */
@RestController
public class OpsController {

    private static final Logger LOGGER = LoggerFactory.getLogger(OpsController.class);

    private final OpsAgent agent;
    private final ConfirmationQueue queue;
    private static final int MAX_TRACES = 100;

    private final List<AlertResultVO> traces = new CopyOnWriteArrayList<>();

    public OpsController(OpsAgent agent, ConfirmationQueue queue) {
        this.agent = agent;
        this.queue = queue;
    }

    /** 健康检查。 */
    @GetMapping("/api/health")
    public Result<Map<String, String>> health() {
        return Result.success(Map.of("status", "ok"));
    }

    /** 告警接入：触发 Agent 处置链，返回根因、Trace 与待确认队列。 */
    @PostMapping("/api/alert")
    public Result<AlertResultVO> alert(@Valid @RequestBody AlertRequestDTO request) {
        LOGGER.info("收到告警：service={}, symptom={}", request.service(), request.symptom());
        AlertResultVO vo = AlertResultVO.from(
                agent.handleAlert(request.service(), request.symptom()));
        traces.add(vo);
        while (traces.size() > MAX_TRACES) {
            traces.remove(0);
        }
        LOGGER.info("处置完成：service={}, engine={}, rootCause={}",
                vo.service(), vo.engine(), vo.rootCause());
        return Result.success(vo);
    }

    /** 历史处置记录。 */
    @GetMapping("/api/traces")
    public Result<List<AlertResultVO>> traces() {
        return Result.success(traces);
    }

    /** 人工确认队列。 */
    @GetMapping("/api/confirmations")
    public Result<List<ConfirmationVO>> confirmations() {
        return Result.success(queue.list().stream().map(ConfirmationVO::from).toList());
    }

    /** 批准写操作并执行。 */
    @PostMapping("/api/confirmations/{id}/approve")
    public Result<ConfirmationVO> approve(@PathVariable long id) {
        try {
            ConfirmationVO vo = ConfirmationVO.from(queue.approve(id));
            LOGGER.info("确认项已批准执行：id={}, tool={}, result={}",
                    vo.id(), vo.tool(), vo.result());
            return Result.success(vo);
        } catch (IllegalArgumentException ex) {
            throw new BizException(ErrorCode.NOT_FOUND, ex.getMessage());
        }
    }

    /** 拒绝写操作。 */
    @PostMapping("/api/confirmations/{id}/reject")
    public Result<ConfirmationVO> reject(@PathVariable long id) {
        try {
            return Result.success(ConfirmationVO.from(queue.reject(id)));
        } catch (IllegalArgumentException ex) {
            throw new BizException(ErrorCode.NOT_FOUND, ex.getMessage());
        }
    }
}
