package cn.mockround.bank;

import cn.mockround.common.Json;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.*;

import static cn.mockround.bank.Bank.*;

@Component
@ConditionalOnProperty(name = "mockround.seed-examples", havingValue = "true", matchIfMissing = true)
public class SeedBank implements ApplicationRunner {
    record Point(String answer, String mistake, String followUp, String clarify) {}
    record Example(long topicId, String title, String url, String concept, String difficulty, String kind,
                   String prompt, String hint, List<Point> points) {}

    private final BankService bank;
    private final Json json;
    private final JdbcClient db;
    private final CuratedBank curated;

    public SeedBank(BankService bank, Json json, JdbcClient db, CuratedBank curated) {
        this.bank = bank;
        this.json = json;
        this.db = db;
        this.curated = curated;
    }

    @Override
    @Transactional(rollbackFor = IOException.class)
    public void run(ApplicationArguments args) throws IOException {
        load("core-01", "questions.json");
        load("core-02", "questions-extension.json");
        curated.load();
    }

    private void load(String batch, String resource) throws IOException {
        if (db.sql("SELECT COUNT(*) FROM seed_log WHERE name=?").param(batch).query(Integer.class).single() > 0) return;
        String data = new ClassPathResource(resource).getContentAsString(StandardCharsets.UTF_8);
        for (var example : json.list(data, Example.class)) insert(example);
        db.sql("INSERT INTO seed_log(name) VALUES(?)").param(batch).update();
    }

    private void insert(Example e) {
        var answers = e.points().stream().map(Point::answer).toList();
        String reference = String.join(" ", answers);
        var source = bank.addMaterial(0, e.topicId(), e.title(), e.url(),
                "教学用自编摘要，链接供核对原始规范", String.join("\n", answers));
        var items = e.points().stream().map(p -> new Item(p.answer(), 1,
                "含义完整且结论正确得 1 分，关键条件不完整得 0.5 分，遗漏或判断错误得 0 分，接受等价表述。",
                p.mistake(), p.followUp(), p.clarify(), source.id(), p.answer())).toList();
        int n = items.size();
        List<Double> partial = new ArrayList<>(Collections.nCopies(n, 0.0));
        partial.set(0, 1.0);
        var trials = List.of(
                new Trial("完整", reference, Collections.nCopies(n, 1.0), "逐项说明全部关键条件，结论正确。", "转题"),
                new Trial("部分正确", answers.getFirst(), partial, "仅说明第一项，其他要点尚未涉及。", items.get(1).followUp()),
                new Trial("典型错误", items.getFirst().mistake(), Collections.nCopies(n, 0.0),
                        "第一项判断错误，剩余要点未提及。", items.getFirst().clarify()));
        var body = new Body(reference, e.hint(), "MockRound 自编教学例题", items, trials);
        var q = bank.save(0, new Draft(e.topicId(),e.concept(),e.difficulty(),e.kind(),e.prompt(),body));
        bank.review(q.id(), "PUBLISH", "内置示例 · 请在教学使用前核对原始规范并进行模型试评", List.of());
    }
}
