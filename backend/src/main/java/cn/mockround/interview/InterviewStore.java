package cn.mockround.interview;

import cn.mockround.common.*;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.stereotype.Repository;

import java.time.LocalDateTime;
import java.util.*;
import static cn.mockround.interview.Interview.*;

@Repository
public class InterviewStore {
    private final JdbcClient db;
    private final Json json;
    private final RowMapper<Session> mapper;

    public InterviewStore(JdbcClient db, Json json) {
        this.db = db;
        this.json = json;
        this.mapper = (r,n) -> new Session(r.getLong("id"),r.getLong("user_id"),r.getString("direction"),
                r.getString("difficulty"),r.getInt("follow_limit"),r.getString("stage"),r.getString("round_id"),
                r.getInt("position_no"),json.list(r.getString("plan"),Slot.class),
                json.read(r.getString("background"),Background.class),r.getObject("created_at",LocalDateTime.class),
                r.getObject("updated_at",LocalDateTime.class),r.getObject("finished_at",LocalDateTime.class),
                r.getBoolean("tailored"), r.getBoolean("guided"), r.getString("kind"));
    }

    public long create(long user, Start start, List<Slot> plan, Background background) {
        String stage = start.guided() ? (background.project().isBlank() ? "QUESTION" : "PROJECT") : "INTRO";
        return insert(user, start.direction(), start.difficulty(), start.followLimit(), stage, plan, background,
                start.tailored(), start.guided(), "TECH");
    }

    public long createCoach(long user, Coaching.Config config, Background background) {
        return insert(user, config.direction(), "综合", config.followLimit(), "COACH", List.of(), background,
                false, config.guided(), config.kind());
    }

    private long insert(long user, String direction, String difficulty, int limit, String stage, List<Slot> plan,
                        Background background, boolean tailored, boolean guided, String kind) {
        var key = new GeneratedKeyHolder();
        db.sql("""
                INSERT INTO interview(user_id,direction,difficulty,follow_limit,stage,round_id,plan,background,tailored,guided,kind)
                    VALUES(?,?,?,?,?,?,?,?,?,?,?)
                """).params(user,direction,difficulty,limit,stage,UUID.randomUUID().toString(),json.write(plan),
                        json.write(background),tailored,guided,kind).update(key);
        return key.getKey().longValue();
    }

    public Session get(long user, long id, boolean lock) {
        return db.sql("SELECT * FROM interview WHERE user_id=? AND id=?" + (lock ? " FOR UPDATE" : ""))
                .params(user,id).query(mapper).optional().orElseThrow(ApiException::missing);
    }

    public List<Session> list(long user) {
        return db.sql("SELECT * FROM interview WHERE user_id=? ORDER BY id DESC").param(user).query(mapper).list();
    }

    public void save(Session s, String stage, int index, List<Slot> plan, Background background) {
        db.sql("""
                UPDATE interview SET stage=?,round_id=?,position_no=?,plan=?,background=?,
                  finished_at=IF(?='FINISHED',COALESCE(finished_at,CURRENT_TIMESTAMP(6)),NULL)
                  WHERE user_id=? AND id=?
                """).params(stage,UUID.randomUUID().toString(),index,json.write(plan),json.write(background),
                        stage,s.userId(),s.id()).update();
    }

    public void delete(long user, long id) {
        if (db.sql("DELETE FROM interview WHERE user_id=? AND id=?").params(user,id).update()==0)
            throw ApiException.missing();
    }
}
