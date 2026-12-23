package cn.mockround.bank;

import cn.mockround.auth.Current;
import cn.mockround.interview.DynamicQuestions;
import cn.mockround.common.ApiException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.web.bind.annotation.*;
import static cn.mockround.bank.Bank.*;

import java.time.LocalDateTime;
import java.util.List;

@RestController
@RequestMapping("/api")
public class BankController {
    private final BankService bank;
    private final JdbcClient db;
    private final DynamicQuestions dynamic;

    public BankController(BankService bank, JdbcClient db, DynamicQuestions dynamic) {
        this.bank = bank;
        this.db = db;
        this.dynamic = dynamic;
    }

    public record Catalog(List<Topic> topics, List<Summary> questions, List<DynamicQuestions.Track> interviewTracks) {}
    public record MaterialForm(long previous, long topicId, String title, String url, String notes, String content) {}
    public record Review(String action, String note, List<Integer> invalidItems) {}
    public record Feedback(long id, long questionId, String message, String reply, LocalDateTime createdAt) {}
    public record Message(String message) {}
    public record Task(long id, String task, String outcome, long elapsedMs, LocalDateTime createdAt) {}

    @GetMapping("/catalog")
    Catalog catalog() { return new Catalog(bank.topics(), bank.catalog(), dynamic.tracks()); }

    @PostMapping("/admin/topics")
    void saveTopic(@RequestBody Topic topic) { bank.saveTopic(topic); }

    @GetMapping("/admin/materials")
    List<Material> materials() { return bank.materials(); }

    @PostMapping("/admin/materials")
    Material material(@RequestBody MaterialForm m) {
        return bank.addMaterial(m.previous(),m.topicId(),m.title(),m.url(),m.notes(),m.content());
    }

    @PostMapping("/admin/materials/{id}/withdraw")
    void withdraw(@PathVariable long id) { bank.withdraw(id); }

    @GetMapping("/admin/questions")
    List<Question> all() { return bank.all(); }

    @PostMapping("/admin/questions")
    Question save(@RequestParam(defaultValue = "0") long previous, @RequestBody Draft draft) {
        return bank.save(previous, draft);
    }

    @DeleteMapping("/admin/questions/{id}")
    void remove(@PathVariable long id) { bank.deleteDraft(id); }

    @PostMapping("/admin/questions/{id}/review")
    Question review(@PathVariable long id, @RequestBody Review form) {
        return bank.review(id, form.action(), form.note(), form.invalidItems());
    }

    @PostMapping("/questions/{id}/feedback")
    void feedback(@PathVariable long id, @RequestBody Message form) {
        BankValidator.text(form.message(),1000,"反馈内容");
        if ("DRAFT".equals(bank.get(id).state())) throw ApiException.missing();
        db.sql("INSERT INTO feedback(user_id,question_id,message) VALUES(?,?,?)")
                .params(Current.id(),id,form.message()).update();
    }

    @GetMapping("/feedback")
    List<Feedback> mine() {
        return db.sql("SELECT id,question_id,message,reply,created_at FROM feedback WHERE user_id=? ORDER BY id DESC")
                .param(Current.id()).query(Feedback.class).list();
    }

    @GetMapping("/admin/feedback")
    List<Feedback> feedback() {
        return db.sql("SELECT id,question_id,message,reply,created_at FROM feedback ORDER BY id DESC")
                .query(Feedback.class).list();
    }

    @PutMapping("/admin/feedback/{id}")
    void reply(@PathVariable long id, @RequestBody Message form) {
        BankValidator.text(form.message(),500,"处理结果");
        if (db.sql("UPDATE feedback SET reply=? WHERE id=?").params(form.message(),id).update()==0)
            throw ApiException.missing();
    }

    @GetMapping("/admin/tasks")
    List<Task> tasks() {
        return db.sql("SELECT * FROM activity_log ORDER BY id DESC LIMIT 100").query(Task.class).list();
    }
}
