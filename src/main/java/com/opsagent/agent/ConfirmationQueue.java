package com.opsagent.agent;

import com.opsagent.tool.OpsTools;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicLong;

/** Human-in-the-loop 确认队列：写操作先入队，人工批准后才真正执行。 */
@Component
public class ConfirmationQueue {

    private static final Logger LOGGER = LoggerFactory.getLogger(ConfirmationQueue.class);

    public static class Item {
        private final long id;
        private final String tool;
        private final String service;
        private final String reason;
        private volatile String status = "pending";
        private volatile String result;

        Item(long id, String tool, String service, String reason) {
            this.id = id; this.tool = tool; this.service = service; this.reason = reason;
        }
        public long getId() { return id; }
        public String getTool() { return tool; }
        public String getService() { return service; }
        public String getReason() { return reason; }
        public String getStatus() { return status; }
        public String getResult() { return result; }
    }

    private final OpsTools tools;
    private final AtomicLong ids = new AtomicLong();
    private final List<Item> items = new CopyOnWriteArrayList<>();

    public ConfirmationQueue(OpsTools tools) {
        this.tools = tools;
    }

    public Item enqueue(String tool, String service, String reason) {
        Item item = new Item(ids.incrementAndGet(), tool, service, reason);
        items.add(item);
        LOGGER.warn("写操作待人工确认：id={}, tool={}, service={}", item.id, tool, service);
        return item;
    }

    public synchronized Item approve(long id) {
        Item item = get(id);
        if ("pending".equals(item.status)) {
            item.result = tools.executeWrite(item.tool, item.service);
            item.status = "approved";
        }
        return item;
    }

    public synchronized Item reject(long id) {
        Item item = get(id);
        if ("pending".equals(item.status)) item.status = "rejected";
        return item;
    }

    public List<Item> list() { return List.copyOf(items); }

    public List<Item> pending() {
        return items.stream().filter(i -> "pending".equals(i.status)).toList();
    }

    private Item get(long id) {
        return items.stream().filter(i -> i.id == id).findFirst()
                .orElseThrow(() -> new IllegalArgumentException("确认项不存在：" + id));
    }
}
