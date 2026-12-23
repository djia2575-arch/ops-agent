package com.opsagent.memory;

import jakarta.annotation.PostConstruct;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** 故障记忆库（H2 + JdbcTemplate）：现象—根因—处置，相似故障先检索再推理。 */
@Component
public class FaultMemory {

    public record Fault(String symptom, String rootCause, String fix, double score) {}

    private final JdbcTemplate jdbc;

    public FaultMemory(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @PostConstruct
    public void init() {
        jdbc.execute("CREATE TABLE IF NOT EXISTS faults("
                + "id BIGINT AUTO_INCREMENT PRIMARY KEY, symptom VARCHAR(512) NOT NULL,"
                + "root_cause VARCHAR(1024) NOT NULL, fix VARCHAR(1024) NOT NULL,"
                + "created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP)");
        Integer count = jdbc.queryForObject("SELECT COUNT(*) FROM faults", Integer.class);
        if (count != null && count == 0) {
            add("数据库连接池耗尽 接口超时", "连接池上限不足且慢查询占用连接", "扩容连接池并优化慢查询");
            add("CPU 飙高 服务无响应", "热点代码死循环或突发流量打满单实例", "先扩容实例，再用 arthas/jstack 定位热点线程");
            add("磁盘写满 日志无法落盘", "日志未轮转，单文件持续增长", "清理历史日志并配置 logrotate 按天轮转");
        }
    }

    public void add(String symptom, String rootCause, String fix) {
        jdbc.update("INSERT INTO faults(symptom,root_cause,fix) VALUES(?,?,?)",
                symptom, rootCause, fix);
    }

    /** 中文二元分词 Jaccard 相似检索，无需分词库。 */
    public List<Fault> recall(String symptom, int topK) {
        List<Fault> all = jdbc.query("SELECT symptom,root_cause,fix FROM faults ORDER BY id DESC LIMIT 500",
                (rs, i) -> new Fault(rs.getString(1), rs.getString(2), rs.getString(3),
                        similarity(symptom, rs.getString(1))));
        return all.stream().filter(f -> f.score() >= 0.05)
                .sorted(Comparator.comparingDouble(Fault::score).reversed())
                .limit(topK).toList();
    }

    public List<Fault> listAll() {
        return jdbc.query("SELECT symptom,root_cause,fix FROM faults ORDER BY id DESC",
                (rs, i) -> new Fault(rs.getString(1), rs.getString(2), rs.getString(3), 0));
    }

    public static double similarity(String a, String b) {
        Set<String> A = bigrams(a), B = bigrams(b);
        if (A.isEmpty() || B.isEmpty()) return 0;
        Set<String> inter = new HashSet<>(A);
        inter.retainAll(B);
        Set<String> union = new HashSet<>(A);
        union.addAll(B);
        return (double) inter.size() / union.size();
    }

    private static Set<String> bigrams(String text) {
        String t = text == null ? "" : text.replaceAll("\\s+", "");
        Set<String> set = new HashSet<>();
        for (int i = 0; i + 1 < t.length(); i++) set.add(t.substring(i, i + 2));
        return set;
    }
}
