package cn.mockround.practice;

import cn.mockround.bank.BankService;
import cn.mockround.common.ApiException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.List;

@Service
public class ProgressService {
    public record Progress(String family, boolean favorite, boolean review, String mastery, long attempts,
                           LocalDateTime lastAt, Long originInterview) {}

    private final JdbcClient db;
    private final BankService bank;

    public ProgressService(JdbcClient db, BankService bank) {
        this.db = db;
        this.bank = bank;
    }

    public List<Progress> all(long user) {
        return db.sql("""
                SELECT l.family, l.favorite, l.review, l.mastery, COUNT(p.id) AS attempts,
                       MAX(p.created_at) AS last_at, l.origin_interview
                  FROM learning_state l
                  LEFT JOIN question q ON q.family=l.family
                  LEFT JOIN practice_attempt p ON p.question_id=q.id AND p.user_id=l.user_id
                 WHERE l.user_id=? GROUP BY l.user_id,l.family
                 ORDER BY last_at DESC
                """).param(user).query(Progress.class).list();
    }

    public void ensure(long user, String family) {
        db.sql("INSERT INTO learning_state(user_id,family) VALUES(?,?) ON DUPLICATE KEY UPDATE user_id=user_id")
                .params(user, family).update();
    }

    public void set(long user, long id, String field, boolean value) {
        String family = bank.published(id).family();
        ensure(user, family);
        String column = switch (field) {
            case "favorite" -> "favorite";
            case "review" -> "review";
            default -> throw ApiException.bad("未知标记");
        };
        db.sql("UPDATE learning_state SET " + column + "=? WHERE user_id=? AND family=?")
                .params(value, user, family).update();
    }

    public void rate(long user, String family, String rating) {
        if (!"MASTERED".equals(rating) && !"REVIEW".equals(rating)) throw ApiException.bad("请选择掌握情况");
        db.sql("UPDATE learning_state SET mastery=?,review=? WHERE user_id=? AND family=?")
                .params(rating, "REVIEW".equals(rating), user, family).update();
    }

    public void assign(long user, String family, long session) {
        ensure(user, family);
        db.sql("UPDATE learning_state SET review=TRUE,origin_interview=? WHERE user_id=? AND family=?")
                .params(session, user, family).update();
    }
}
