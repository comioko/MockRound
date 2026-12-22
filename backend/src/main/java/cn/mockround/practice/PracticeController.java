package cn.mockround.practice;

import cn.mockround.ai.GradingService;
import cn.mockround.auth.Current;
import cn.mockround.bank.Bank.*;
import cn.mockround.bank.BankService;
import cn.mockround.bank.BankValidator;
import cn.mockround.common.*;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDateTime;
import java.util.*;

import static cn.mockround.ai.Evaluation.*;

@RestController
@RequestMapping("/api/practice")
public class PracticeController {
    private final JdbcClient db;
    private final Json json;
    private final BankService bank;
    private final ProgressService progress;
    private final GradingService grading;

    public PracticeController(JdbcClient db, Json json, BankService bank, ProgressService progress, GradingService grading) {
        this.db = db;
        this.json = json;
        this.bank = bank;
        this.progress = progress;
        this.grading = grading;
    }

    public record Answer(String mode, String answer, boolean usedHint, UUID requestId) {}
    public record Rating(String value) {}
    record Row(long id, long questionId, String answer, String mode, boolean usedHint, String selfRating,
               String assessment, LocalDateTime createdAt, Long originInterview) {}
    public record Attempt(long id, Summary question, String answer, String mode, boolean usedHint, String selfRating,
                   LocalDateTime createdAt, Long originInterview, Result result, Explanation explanation, String correction) {}

    @PostMapping("/{questionId}")
    Attempt create(@PathVariable long questionId, @RequestBody Answer body) {
        BankValidator.text(body.answer(),4000,"回答");
        if (body.requestId() == null || !List.of("AI","SELF").contains(Objects.toString(body.mode(),"")))
            throw ApiException.bad("作答方式或请求编号无效");
        long user = Current.id();
        Question q = bank.published(questionId);
        progress.ensure(user,q.family());
        int inserted = db.sql("""
                INSERT IGNORE INTO practice_attempt(user_id,question_id,request_id,answer,mode,used_hint,origin_interview)
                  SELECT user_id,?,?,?,?,?,origin_interview FROM learning_state WHERE user_id=? AND family=?
                """).params(questionId,body.requestId().toString(),body.answer().strip(),body.mode(),body.usedHint(),user,q.family()).update();
        long id = db.sql("SELECT id FROM practice_attempt WHERE user_id=? AND request_id=?")
                .params(user,body.requestId().toString()).query(Long.class).single();
        var row = get(id);
        if (row.questionId()!=questionId || !body.answer().strip().equals(row.answer()) || !body.mode().equals(row.mode()))
            throw ApiException.conflict("本次作答已提交，请刷新后重试");
        if (inserted == 1 && "AI".equals(body.mode())) {
            try { evaluate(row,q); }
            catch (ApiException ignored) { /* Keep the submitted answer available for retry. */ }
        }
        return render(get(id));
    }

    @GetMapping("/history")
    List<Summary> attempted() {
        return db.sql("""
                SELECT q.id,q.family,q.revision,q.topic_id,q.concept,q.difficulty,q.kind,q.prompt
                  FROM question q JOIN practice_attempt p ON p.question_id=q.id
                 WHERE p.id IN (
                    SELECT MAX(a.id) FROM practice_attempt a JOIN question v ON a.question_id=v.id
                    WHERE a.user_id=? GROUP BY v.family
                 ) ORDER BY p.id DESC
                """).param(Current.id()).query(Summary.class).list();
    }

    @GetMapping("/{questionId}")
    List<Attempt> history(@PathVariable long questionId, @RequestParam(required=false) Long before) {
        var q = bank.get(questionId);
        if (!q.state().equals("PUBLISHED") && db.sql("SELECT COUNT(*) FROM practice_attempt WHERE question_id=? AND user_id=?")
                .params(questionId,Current.id()).query(Integer.class).single()==0) throw ApiException.missing();
        return db.sql("""
                SELECT p.* FROM practice_attempt p JOIN question q ON p.question_id=q.id
                 WHERE p.user_id=? AND q.family=? AND p.id<? ORDER BY p.id DESC LIMIT 30
                """).params(Current.id(),q.family(),before==null?Long.MAX_VALUE:before).query(Row.class).list().stream().map(this::render).toList();
    }

    @PostMapping("/attempts/{id}/retry")
    Attempt retry(@PathVariable long id) {
        var row = get(id);
        if ("AI".equals(row.mode()) && row.assessment()==null) evaluate(row,bank.get(row.questionId()));
        return render(get(id));
    }

    @PutMapping("/attempts/{id}/rating")
    Attempt rate(@PathVariable long id, @RequestBody Rating body) {
        var row = get(id);
        progress.rate(Current.id(),bank.get(row.questionId()).family(),body.value());
        db.sql("UPDATE practice_attempt SET self_rating=? WHERE id=? AND user_id=?")
                .params(body.value(),id,Current.id()).update();
        return render(get(id));
    }

    private void evaluate(Row row, Question q) {
        var grade = grading.evaluate(q,List.of(new Turn(q.prompt(),row.answer())),false,true);
        db.sql("UPDATE practice_attempt SET assessment=? WHERE id=? AND user_id=? AND assessment IS NULL")
                .params(json.write(grade),row.id(),Current.id()).update();
    }

    private Row get(long id) {
        return db.sql("SELECT * FROM practice_attempt WHERE id=? AND user_id=?")
                .params(id,Current.id()).query(Row.class).optional().orElseThrow(ApiException::missing);
    }

    private Attempt render(Row row) {
        var q = bank.get(row.questionId());
        var result = row.assessment() == null ? null : grading.display(q,json.read(row.assessment(), Grade.class), bank.beforeCorrection(q,row.createdAt()));
        return new Attempt(row.id(),q.summary(),row.answer(),row.mode(),row.usedHint(),row.selfRating(),
                row.createdAt(),row.originInterview(),result,bank.explain(q),
                "DISABLED".equals(q.state()) ? q.reviewNote() : "");
    }
}
