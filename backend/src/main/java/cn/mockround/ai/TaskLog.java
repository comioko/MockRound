package cn.mockround.ai;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

@Component
public class TaskLog {
    private final JdbcClient db;

    public TaskLog(JdbcClient db) { this.db = db; }

    public void record(String name, String status, long started) {
        db.sql("INSERT INTO activity_log(task,outcome,elapsed_ms) VALUES (?,?,?)")
                .params(name,status,(System.nanoTime() - started) / 1_000_000).update();
    }
}
