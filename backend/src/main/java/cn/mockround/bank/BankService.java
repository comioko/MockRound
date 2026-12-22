package cn.mockround.bank;

import cn.mockround.common.*;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;

import static cn.mockround.bank.Bank.*;
import static cn.mockround.bank.BankValidator.text;

@Service
public class BankService {
    private final JdbcClient db;
    private final Json json;
    private final RowMapper<Question> mapper;

    public BankService(JdbcClient db, Json json) {
        this.db = db;
        this.json = json;
        this.mapper = (r, n) -> new Question(r.getLong("id"), r.getString("family"), r.getInt("revision"),
                r.getLong("topic_id"), r.getString("concept"), r.getString("difficulty"), r.getString("kind"),
                r.getString("prompt"), json.read(r.getString("body"), Body.class), r.getString("state"),
                r.getString("review_note"), json.list(r.getString("invalid_items"), Integer.class),
                r.getTimestamp("created_at").toLocalDateTime());
    }

    public List<Topic> topics() {
        return db.sql("SELECT * FROM topic ORDER BY id").query(Topic.class).list();
    }

    public Topic topic(long id) {
        return db.sql("SELECT * FROM topic WHERE id=?").param(id).query(Topic.class)
                .optional().orElseThrow(() -> ApiException.bad("知识分类不存在"));
    }

    public void saveTopic(Topic t) {
        text(t.name(), 48, "分类名称");
        text(t.summary(), 200, "分类简介");
        text(t.directions(), 300, "适用方向");
        var directions = Arrays.stream(t.directions().split("[,，]")).map(String::strip)
                .filter(s -> !s.isBlank()).distinct().toList();
        if (directions.isEmpty() || directions.stream().anyMatch(d -> d.length() > 40))
            throw ApiException.bad("每个求职方向需要 1 至 40 字");
        String names = String.join(",", directions);
        if (t.id() == 0) {
            db.sql("INSERT INTO topic(name,directions,summary) VALUES(?,?,?)").params(t.name(), names, t.summary()).update();
        } else if (db.sql("UPDATE topic SET name=?,directions=?,summary=? WHERE id=?")
                .params(t.name(), names, t.summary(), t.id()).update() == 0) throw ApiException.missing();
    }

    public List<Material> materials() {
        return db.sql("SELECT * FROM material ORDER BY id DESC").query(Material.class).list();
    }

    public Material material(long id) {
        return db.sql("SELECT * FROM material WHERE id=?").param(id).query(Material.class)
                .optional().orElseThrow(ApiException::missing);
    }

    public List<Material> supplements(long topicId) {
        return db.sql("SELECT * FROM material WHERE topic_id=? AND state='ACTIVE' ORDER BY id DESC LIMIT 80")
                .param(topicId).query(Material.class).list();
    }

    @Transactional
    public Material addMaterial(long previous, long topicId, String title, String url, String notes, String content) {
        topic(topicId);
        text(title, 180, "资料标题");
        text(content, 60000, "资料正文");
        text(notes, 300, "资料版本与使用说明");
        if (url == null || url.length() > 1000) throw ApiException.bad("资料链接最多 1000 字");
        BankValidator.url(url);
        String family = UUID.randomUUID().toString();
        int revision = 1;
        if (previous > 0) {
            Material old = material(previous);
            if (db.sql("UPDATE material SET state='ARCHIVED' WHERE id=? AND state='ACTIVE'").param(previous).update() == 0)
                throw ApiException.conflict("请从当前可用版本更新资料");
            family = old.family();
            revision = old.revision() + 1;
        }
        var key = new GeneratedKeyHolder();
        db.sql("INSERT INTO material(family,revision,topic_id,title,url,notes,content,state) VALUES(?,?,?,?,?,?,?,'ACTIVE')")
                .params(family, revision, topicId, title.strip(), url, notes, content.strip()).update(key);
        return material(key.getKey().longValue());
    }

    @Transactional
    public void withdraw(long id) {
        material(id);
        db.sql("UPDATE material SET state='WITHDRAWN' WHERE id=?").param(id).update();
        db.sql("""
                UPDATE question q JOIN question_material m ON q.id=m.question_id
                   SET q.state='DISABLED',q.corrected_at=CURRENT_TIMESTAMP(6),q.review_note='依据资料已撤回，请补充资料后重新审核'
                 WHERE m.material_id=? AND q.state='PUBLISHED'
                """).param(id).update();
    }

    public List<Summary> catalog() {
        return db.sql("""
                SELECT id,family,revision,topic_id,concept,difficulty,kind,prompt
                  FROM question WHERE state='PUBLISHED' ORDER BY topic_id,id
                """).query(Summary.class).list();
    }

    public List<Question> all() {
        return db.sql("SELECT * FROM question ORDER BY id DESC").query(mapper).list();
    }

    public Question get(long id) {
        return db.sql("SELECT * FROM question WHERE id=?").param(id).query(mapper)
                .optional().orElseThrow(ApiException::missing);
    }

    public boolean beforeCorrection(Question q, java.time.LocalDateTime recordedAt) {
        if (!"DISABLED".equals(q.state()) || recordedAt == null) return false;
        return db.sql("SELECT COUNT(*) FROM question WHERE id=? AND corrected_at>?")
                .params(q.id(),recordedAt).query(Integer.class).single()==1;
    }

    public Question published(long id) {
        Question q = get(id);
        if (!"PUBLISHED".equals(q.state())) throw ApiException.missing();
        return q;
    }

    public List<Source> sources(Question q) {
        var materials = references(q.body().items(), false);
        return q.body().items().stream().map(i -> {
            var m = materials.get(i.materialId());
            boolean gone = "WITHDRAWN".equals(m.state());
            return new Source(m.id(), m.title(), gone ? "" : m.url(), m.revision(), gone ? "" : i.quote(), gone);
        }).toList();
    }

    public Explanation explain(Question q) {
        return new Explanation(q.body().reference(), q.body().items().stream().map(Item::point).toList(), sources(q));
    }

    private Map<Long, Material> references(List<Item> items, boolean lock) {
        if (items == null || items.isEmpty()) return Map.of();
        var ids = items.stream().filter(Objects::nonNull).map(Item::materialId).distinct().toList();
        if (ids.isEmpty()) return Map.of();
        return db.sql("SELECT * FROM material WHERE id IN (:ids)" + (lock ? " FOR UPDATE" : ""))
                .param("ids", ids).query(Material.class).list().stream()
                .collect(Collectors.toMap(Material::id, Function.identity()));
    }

    @Transactional
    public Question save(long previous, Draft d) {
        topic(d.topicId());
        if (d.body() == null) throw ApiException.bad("缺少题目内容");
        var refs = references(d.body().items(), true);
        BankValidator.draft(d, refs, false);
        String family = UUID.randomUUID().toString();
        int revision = 1;
        long id = 0;
        if (previous > 0) {
            Question old = locked(previous);
            family = old.family();
            if ("DRAFT".equals(old.state())) {
                id = old.id();
                db.sql("""
                        UPDATE question SET topic_id=?,concept=?,difficulty=?,kind=?,prompt=?,body=?,review_note=''
                         WHERE id=?
                        """).params(d.topicId(), d.concept(), d.difficulty(), d.kind(), d.prompt(), json.write(d.body()), id).update();
                db.sql("DELETE FROM question_material WHERE question_id=?").param(id).update();
            } else {
                var newest = db.sql("SELECT * FROM question WHERE family=? ORDER BY revision DESC LIMIT 1 FOR UPDATE")
                        .param(family).query(mapper).single();
                if ("DRAFT".equals(newest.state())) throw ApiException.conflict("该题已有待审草稿，请编辑现有草稿");
                revision = newest.revision() + 1;
            }
        }
        if (id == 0) {
            var key = new GeneratedKeyHolder();
            db.sql("""
                    INSERT INTO question(family,revision,topic_id,concept,difficulty,kind,prompt,body,state)
                    VALUES(?,?,?,?,?,?,?,?,'DRAFT')
                    """).params(family,revision,d.topicId(),d.concept(),d.difficulty(),d.kind(),d.prompt(),json.write(d.body())).update(key);
            id = key.getKey().longValue();
        }
        for (long materialId : refs.keySet())
            db.sql("INSERT INTO question_material VALUES (?,?)").params(id, materialId).update();
        return get(id);
    }

    private Question locked(long id) {
        return db.sql("SELECT * FROM question WHERE id=? FOR UPDATE").param(id).query(mapper)
                .optional().orElseThrow(ApiException::missing);
    }

    @Transactional
    public Question review(long id, String action, String note, List<Integer> invalid) {
        Question q = locked(id);
        if (note == null || note.length() > 500) throw ApiException.bad("审核意见最多 500 字");
        if ("DISABLE".equals(action)) {
            if ("DRAFT".equals(q.state())) throw ApiException.conflict("草稿尚未发布");
            text(note, 500, "停用原因");
            if (invalid == null || invalid.stream().anyMatch(n -> n == null || n < 0 || n >= q.body().items().size()))
                throw ApiException.bad("评分项编号有误");
            db.sql("UPDATE question SET state='DISABLED', corrected_at=CURRENT_TIMESTAMP(6), review_note=?, invalid_items=? WHERE id=?")
                    .params(note, json.write(invalid), id).update();
        } else {
            if (!"DRAFT".equals(q.state())) throw ApiException.conflict("该题已经审核，请刷新");
            if ("PUBLISH".equals(action)) {
                BankValidator.draft(q.draft(), references(q.body().items(), true), true);
                db.sql("UPDATE question SET state='ARCHIVED' WHERE family=? AND state='PUBLISHED'").param(q.family()).update();
                db.sql("UPDATE question SET state='PUBLISHED',review_note=? WHERE id=?").params(note, id).update();
            } else if ("REJECT".equals(action)) {
                text(note, 500, "退回原因");
                db.sql("UPDATE question SET review_note=? WHERE id=?").params(note, id).update();
            } else throw ApiException.bad("无效审核操作");
        }
        return get(id);
    }

    @Transactional
    public void deleteDraft(long id) {
        if (!"DRAFT".equals(locked(id).state())) throw ApiException.conflict("仅允许删除未发布的草稿");
        db.sql("DELETE FROM question_material WHERE question_id=?").param(id).update();
        db.sql("DELETE FROM question WHERE id=?").param(id).update();
    }
}
