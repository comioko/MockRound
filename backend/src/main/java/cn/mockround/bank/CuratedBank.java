package cn.mockround.bank;

import cn.mockround.common.Json;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.*;
import static cn.mockround.bank.Bank.*;

/** A separately versioned teaching batch; topic names are resolved without assuming database IDs. */
@Service
public class CuratedBank {
    static final String BATCH = "curated-2026-12-01";
    static final List<String> FILES = List.of("questions-backend.json", "questions-frontend.json", "questions-database-testing.json");
    record Reference(String title, String url) {}
    record Example(String key, String topic, String title, String url, List<Reference> inspiration,
                   String concept, String difficulty, String kind, String prompt, String hint,
                   List<SeedBank.Point> points, List<Trial> trials) {}
    static final List<Topic> TOPICS = List.of(
            new Topic(0,"Java 基础","Java 后端","参数传递、对象契约、字符串与资源管理"),
            new Topic(0,"JVM","Java 后端","运行时内存、对象可达性与垃圾回收边界"),
            new Topic(0,"操作系统","Java 后端,数据库开发,软件测试","进程线程、资源共享与死锁预防"),
            new Topic(0,"数据库事务","Java 后端,数据库开发,软件测试","事务隔离、并发更新、锁与原子性"),
            new Topic(0,"JavaScript","前端开发","执行顺序、作用域、引用与异步状态"),
            new Topic(0,"Vue","前端开发","响应式更新、组件通信和列表身份"),
            new Topic(0,"浏览器与网络","前端开发","事件传播、缓存验证和浏览器存储")
    );

    private final BankService bank;
    private final JdbcClient db;
    private final Json json;

    public CuratedBank(BankService bank, JdbcClient db, Json json) {
        this.bank = bank;
        this.db = db;
        this.json = json;
    }

    @Transactional(rollbackFor = IOException.class)
    public void load() throws IOException {
        // Claim and import in one transaction. A competing startup waits for the same unique batch key.
        if (db.sql("INSERT IGNORE INTO seed_log(name) VALUES(?)").param(BATCH).update()==0) return;
        for (Topic definition : TOPICS) {
            if (bank.topics().stream().noneMatch(t -> t.name().equals(definition.name()))) bank.saveTopic(definition);
        }
        Map<String,Long> topics = new HashMap<>();
        bank.topics().forEach(t -> topics.put(t.name(),t.id()));
        for (String file : FILES) {
            var resource = new ClassPathResource(file).getContentAsString(StandardCharsets.UTF_8);
            for (Example e : json.list(resource,Example.class)) {
                Long topic = topics.get(e.topic());
                if (topic==null) throw new IllegalArgumentException("题目分类未定义：" + e.topic());
                var content = String.join("\n",e.points().stream().map(SeedBank.Point::answer).toList());
                var material = bank.addMaterial(0,topic,e.title(),e.url(),
                        "MockRound 自编教学摘要，非来源逐字摘录；适用于本题约定的场景。来源用于核对原理和版本。",content);
                var body = body(e,material.id());
                var question = bank.save(0,new Draft(topic,e.concept(),e.difficulty(),e.kind(),e.prompt(),body));
                bank.review(question.id(),"PUBLISH","公开资料核对的自编教学题 · 含编辑样例；未经独立教师盲评，正式教学前请复核",List.of());
            }
        }
    }

    static Body body(Example e, long material) {
        var items = e.points().stream().map(p -> new Item(p.answer(),1,
                "接受含义等价的口语表达。结论与关键条件完整得 1 分，仅遗漏部分必要条件得 0.5 分；有误或未提及得 0 分。",
                p.mistake(),p.followUp(),p.clarify(),material,p.answer())).toList();
        String origin = "MockRound 自编教学题 · " + e.key();
        if (e.inspiration()!=null && !e.inspiration().isEmpty())
            origin += " · 选题参考：" + String.join("、",e.inspiration().stream().map(Reference::title).distinct().toList());
        return new Body(String.join("\n",e.points().stream().map(SeedBank.Point::answer).toList()),
                e.hint(),origin,items,e.trials());
    }
}
