package com.opsagent;

import com.opsagent.agent.ConfirmationQueue;
import com.opsagent.tool.OpsTools;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** 人工确认队列：批准才执行、拒绝不执行、重复批准幂等、未知 id 抛错。 */
class ConfirmationQueueTest {

    private final ConfirmationQueue queue = new ConfirmationQueue(new OpsTools());

    @Test
    void approveExecutesOnce() {
        var item = queue.enqueue("restart_service", "order-service", "CPU 打满");
        assertEquals("pending", item.getStatus());
        var approved = queue.approve(item.getId());
        assertEquals("approved", approved.getStatus());
        assertTrue(approved.getResult().contains("已重启"));
        // 重复批准幂等，不重复执行
        assertEquals(approved.getResult(), queue.approve(item.getId()).getResult());
        assertTrue(queue.pending().isEmpty());
    }

    @Test
    void rejectDoesNotExecute() {
        var item = queue.enqueue("scale_db_pool", "order-service", "连接池打满");
        var rejected = queue.reject(item.getId());
        assertEquals("rejected", rejected.getStatus());
        assertEquals(null, rejected.getResult());
    }

    @Test
    void unknownIdThrows() {
        assertThrows(IllegalArgumentException.class, () -> queue.approve(9999L));
    }
}
