package com.opsagent;

import com.opsagent.memory.FaultMemory;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

import static org.junit.jupiter.api.Assertions.*;

class FaultMemoryTest {

    static FaultMemory newMemory() {
        var ds = new DriverManagerDataSource(
                "jdbc:h2:mem:test" + System.nanoTime() + ";DB_CLOSE_DELAY=-1", "sa", "");
        FaultMemory memory = new FaultMemory(new JdbcTemplate(ds));
        memory.init();
        return memory;
    }

    @Test
    void seedAndRecall() {
        var hits = newMemory().recall("接口超时 数据库连接池耗尽", 3);
        assertFalse(hits.isEmpty());
        assertTrue(hits.get(0).symptom().contains("连接池"));
        assertTrue(hits.get(0).score() > 0.3);
    }

    @Test
    void addAndRecall() {
        FaultMemory memory = newMemory();
        memory.add("Redis 内存打满 写入失败", "maxmemory 过小且无淘汰策略", "扩容并设 allkeys-lru");
        var hits = memory.recall("Redis 内存满了写不进去", 3);
        assertTrue(hits.stream().anyMatch(h -> h.symptom().contains("Redis")));
    }

    @Test
    void similarity() {
        assertEquals(1.0, FaultMemory.similarity("连接池耗尽", "连接池耗尽"));
        assertTrue(FaultMemory.similarity("连接池耗尽", "磁盘写满") < 0.5);
    }
}
