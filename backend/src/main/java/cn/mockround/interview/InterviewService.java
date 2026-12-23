package cn.mockround.interview;

import cn.mockround.ai.*;
import cn.mockround.bank.*;
import cn.mockround.bank.Bank.*;
import cn.mockround.common.ApiException;
import cn.mockround.practice.ProgressService;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.*;
import java.util.*;
import java.util.stream.Collectors;

import static cn.mockround.ai.Evaluation.*;
import static cn.mockround.interview.Interview.*;

@Service
public class InterviewService {
    private final InterviewStore store;
    private final InterviewPlanner planner;
    private final DynamicQuestions dynamic;
    private final Coaching coach;
    private final ProjectDialogue projectDialogue;
    private final BankService bank;
    private final TransactionTemplate tx;
    private final ModelClient ai;
    private final GradingService grading;
    private final ProgressService progress;
    private final JdbcClient db;

    public InterviewService(InterviewStore store, BankService bank, TransactionTemplate tx, ModelClient ai,
                            GradingService grading, ProgressService progress, JdbcClient db, InterviewPlanner planner,
                            Coaching coach, ProjectDialogue projectDialogue, DynamicQuestions dynamic) {
        this.dynamic = dynamic;
        this.coach = coach;
        this.projectDialogue = projectDialogue;
        this.planner = planner;
        this.store = store;
        this.bank = bank;
        this.tx = tx;
        this.ai = ai;
        this.grading = grading;
        this.progress = progress;
        this.db = db;
    }

    public Screen start(long user, Start config) {
        BankValidator.text(config.direction(),40,"求职方向");
        if (config.count()<1 || config.count()>10 || config.followLimit()<0 || config.followLimit()>2)
            throw ApiException.bad("主问题数应为 1 至 10，每题最多追问 2 次");
        String project = Objects.toString(config.project(),"").strip();
        if (project.length()>4000) throw ApiException.bad("项目经历最多 4000 字");
        if (!List.of("BANK", "AI").contains(Objects.toString(config.questionMode(), "BANK")))
            throw ApiException.bad("请选择有效的出题方式");
        if (Objects.toString(config.jobDescription(), "").length() > 4000) throw ApiException.bad("岗位描述最多 4000 字");
        if (config.dynamic() && config.guided()) throw ApiException.bad("辅导模式使用题库练习，请切换到模拟模式进行动态出题");
        var slots = config.dynamic() ? dynamic.prepare(config) : planner.select(config);
        String projectPrompt = project.isBlank() ? "" : projectPrompt(project);
        long id = Objects.requireNonNull(tx.execute(status -> {
            // Freeze only still-published versions after the optional external project call.
            for (var slot : slots) {
                if (slot.snapshot() == null) bank.published(slot.questionId());
                else for (var source : slot.snapshot().sources()) {
                    // Keep withdrawal ordered after this session commit, never between the final check and save.
                    boolean gone = source.withdrawn() || source.id() > 0 && db.sql("SELECT state FROM material WHERE id=? FOR SHARE")
                            .param(source.id()).query(String.class).optional().map("WITHDRAWN"::equals).orElse(true);
                    if (gone) throw ApiException.conflict("出题依据已撤回，请重新准备面试");
                }
            }
            var background = new Background(project,null,projectPrompt,null);
            if (!project.isBlank()) background = background.withProjectDialogue(background.projectState());
            return store.create(user,config,slots,background);
        }));
        return view(user,id);
    }

    record ProjectQuestion(String question) {}

    public Screen startCoach(long user, Coaching.Config config) {
        var background = coach.start(config);
        long id = store.createCoach(user,config,background);
        return view(user,id);
    }

    private String projectPrompt(String text) {
        if (ai.configured()) {
            try {
                var q = ai.request("项目提问","""
                        仅根据已确认的项目经历，提出一道聚焦学生本人技术决策及理由的中文面试题，不涉及个人联系方式。
                        不能复述简历，不虚构数字或经历。只返回 {"question":"不超过 120 字的一个问句？"}
                        """,Map.of("project",text), ProjectQuestion.class,true).question();
                if (q!=null && q.length()<=120 && q.endsWith("？")) return q;
            } catch (ApiException ignored) { }
        }
        return "请结合你选定的项目，介绍一个由你负责的技术决策。你当时考虑过哪些方案，为什么这样选？";
    }

    public List<Card> history(long user) { return store.list(user).stream().map(this::card).toList(); }

    private Card card(Session s) {
        var practice = s.background().coaching();
        int answered = s.isCoaching() ? (practice.hasAnswer() ? 1 : 0)
                : (int)s.plan().stream().filter(a -> a.awaitingRepeat() || !a.turns().isEmpty()).count();
        int follows = s.isCoaching() ? Math.max(0,practice.answers().size()-1)
                : s.plan().stream().mapToInt(a -> Math.max(0,a.answers().size()-1)).sum()
                    + Math.max(0,s.background().projectState().answers().size()-1);
        return new Card(s.id(),s.direction(),s.difficulty(),s.processing() ? "GRADING" : s.stage(),s.isCoaching() ? 1 : s.plan().size(),
                answered,follows,!s.background().project().isBlank(),s.createdAt(),s.finishedAt(),
                s.tailored(),s.guided(),s.kind(),s.followLimit(),
                s.plan().stream().anyMatch(slot -> slot.snapshot() != null) ? "AI" : "BANK");
    }

    public Screen view(long user,long id) {
        Session s = store.get(user,id,false);
        if (s.isCoaching()) {
            var practice = s.background().coaching();
            String prompt = s.finished() ? "本次陪练已结束，你可以查看问答和复盘建议。" :
                    s.processing() ? "回答已保存，正在准备反馈…" : practice.prompt();
            return new Screen(card(s),s.roundId(),1,prompt,coach.title(s),practice.answers().size(),
                    expired(s),practice.answers(),s.guided() && "COACH".equals(s.stage()) ? coach.hint(s) : "",null,practice.preset(),false);
        }
        Slot slot = s.current();
        String prompt = switch (s.stage()) {
            case "INTRO" -> INTRO;
            case "PROJECT" -> s.background().projectState().prompt();
            case "QUESTION" -> slot.follow()!=null ? slot.follow().question() : question(slot).prompt();
            case "GRADING", "PROJECT_THINKING" -> "回答已保存，正在决定下一步…";
            case "FEEDBACK" -> "本题已完成，请查看反馈。";
            default -> END;
        };
        List<Answer> history = new ArrayList<>();
        if (s.background().intro()!=null) history.add(s.background().intro());
        history.addAll(s.background().projectState().answers());
        for (Slot a : s.plan()) {
            for (var prior : a.rehearsals()) history.addAll(prior.answers());
            history.addAll(a.answers());
        }
        String hint = s.guided() && "QUESTION".equals(s.stage()) ? question(slot).body().hint() : "";
        Entry feedback = s.guided() && "FEEDBACK".equals(s.stage()) ? entry(s, slot) : null;
        boolean project = "PROJECT".equals(s.stage()) || s.projectThinking();
        return new Screen(card(s),s.roundId(),s.positionNo()+1,prompt,project ? "项目经历" : slot.topic(),
                project ? s.background().projectState().answers().size() : slot.follow()==null ? 0 : slot.answers().size(),
                expired(s),history,hint,feedback,false,slot.awaitingRepeat());
    }

    private boolean expired(Session s) {
        return s.processing() && s.updatedAt().plusSeconds(30).isBefore(LocalDateTime.now(ZoneId.of("Asia/Shanghai")));
    }

    public Screen submit(long user,long id,Submit body) {
        if (body.roundId()==null) throw ApiException.bad("缺少轮次编号");
        // First transaction persists the confirmed transcript; the external call never holds a database lock.
        Session work = tx.execute(status -> {
            Session s = store.get(user,id,true);
            if (s.finished() || !s.roundId().equals(body.roundId().toString())) return null;
            if (s.processing()) {
                if (expired(s)) {
                    if (s.projectThinking()) saveProject(s,s.background().projectState().complete("RECOVERED"));
                    else if (s.isCoaching()) saveCoach(s,coach.next(s,false));
                    else saveGrade(s,null);
                }
                return null;
            }
            if ("END".equals(body.action())) {
                if (s.isCoaching() && s.background().coaching().hasAnswer()) {
                    store.save(s,"COMMENTING",0,s.plan(),s.background());
                    return store.get(user,id,false);
                }
                var plan = !s.isCoaching() && s.current().awaitingRepeat()
                        ? replace(s,s.positionNo(),s.current().lastSubmitted()) : s.plan();
                store.save(s,"FINISHED",s.positionNo(),plan,s.background());
                return null;
            }
            if ("FEEDBACK".equals(s.stage()) && s.guided()) {
                if ("NEXT".equals(body.action())) advance(s, s.current());
                else if ("REPEAT".equals(body.action()) && s.current().rehearsals().size() < 2) {
                    store.save(s,"QUESTION",s.positionNo(),replace(s,s.positionNo(),s.current().repeat()),s.background());
                } else throw ApiException.bad("请选择下一题，每题最多可重答两次");
                return null;
            }
            boolean skip = "SKIP".equals(body.action());
            if (!skip) {
                if (!"ANSWER".equals(body.action()) || !List.of("VOICE","TEXT").contains(Objects.toString(body.inputMode(),"")))
                    throw ApiException.bad("无效的作答操作");
                BankValidator.text(body.text(),4000,"回答");
            }
            var bg = s.background();
            if (s.isCoaching()) {
                var updated = bg.withCoaching(bg.coaching().answer(body,s.roundId()));
                store.save(s,"GRADING",0,s.plan(),updated);
                return store.get(user,id,false);
            }
            if ("PROJECT".equals(s.stage())) {
                var state = bg.projectState().answer(body,s.roundId());
                if (skip || state.answers().size()>s.followLimit()) {
                    saveProject(s,state.complete(skip ? "SKIPPED" : "LIMIT"));
                    return null;
                }
                store.save(s,"PROJECT_THINKING",s.positionNo(),s.plan(),bg.withProjectDialogue(state));
                return store.get(user,id,false);
            }
            var slot = s.current();
            boolean intro = s.stage().equals("INTRO");
            var follow = slot.follow();
            String prompt = intro ? INTRO :
                    follow==null ? question(slot).prompt() : follow.question();
            var answer = new Answer(s.roundId(),prompt,skip ? "" : body.text().strip(),skip ? "SKIP" : body.inputMode(),
                    follow==null ? null : follow.index(),follow==null ? "" : follow.trigger(),skip);
            if (intro) {
                store.save(s,!bg.project().isBlank() ? "PROJECT" : "QUESTION",s.positionNo(),s.plan(),bg.withIntro(answer));
                return null;
            }
            if (skip && slot.awaitingRepeat()) {
                advance(s,slot.lastSubmitted());
                return null;
            }
            var updated = slot.add(answer, s.guided() && body.usedHint());
            if (skip) {
                completeQuestion(s,updated);
                return null;
            }
            store.save(s,"GRADING",s.positionNo(),replace(s,s.positionNo(),updated),bg);
            return store.get(user,id,false);
        });

        if (work!=null && work.projectThinking()) {
            var next = projectDialogue.next(work.direction(),work.background().project(),work.followLimit(),
                    work.background().projectState(),true);
            tx.executeWithoutResult(status -> {
                Session current = store.get(user,id,true);
                if (current.projectThinking() && current.roundId().equals(work.roundId())) saveProject(current,next);
            });
        } else if (work!=null && work.isCoaching()) {
            var next = coach.next(work,true);
            tx.executeWithoutResult(status -> {
                Session current = store.get(user,id,true);
                if (current.processing() && current.roundId().equals(work.roundId())) saveCoach(current,next);
            });
        } else if (work!=null) {
            Grade grade = tryGrade(work.current(),true);
            tx.executeWithoutResult(status -> {
                Session current = store.get(user,id,true);
                if (current.processing() && current.roundId().equals(work.roundId())) saveGrade(current,grade);
            });
        }
        return view(user,id);
    }

    private void saveCoach(Session session, Coaching.State next) {
        store.save(session,next.prompt().isBlank() ? "FINISHED" : "COACH",0,session.plan(),
                session.background().withCoaching(next));
    }

    private void saveProject(Session session, ProjectDialogue.State next) {
        store.save(session,next.prompt().isBlank() ? "QUESTION" : "PROJECT",session.positionNo(),session.plan(),
                session.background().withProjectDialogue(next));
    }

    public Report retryCoach(long user, long id) {
        var s = store.get(user,id,false);
        if (!s.finished() || !s.isCoaching()) throw ApiException.bad("请选择已完成的专项陪练");
        var state = s.background().coaching();
        if (state.feedback() == null || !state.feedback().selfCheck()) return report(user,id);
        var review = coach.review(s,true);
        if (review.selfCheck()) throw ApiException.conflict("暂未获得可核对的点评，已保留问答与自查提纲");
        tx.executeWithoutResult(status -> {
            Session latest = store.get(user,id,true);
            if (latest.roundId().equals(s.roundId())) saveCoach(latest,state.reviewed(review));
        });
        return report(user,id);
    }

    private Question question(Slot slot) {
        return slot.snapshot() == null ? bank.get(slot.questionId()) : slot.snapshot().question();
    }

    /** Preserve the frozen evidence while respecting a later source withdrawal. */
    private List<Source> sources(Slot slot) {
        if (slot.snapshot() == null) return bank.sources(question(slot));
        return slot.snapshot().sources().stream().map(source -> {
            boolean gone = source.withdrawn();
            if (source.id() > 0) {
                try { gone |= "WITHDRAWN".equals(bank.material(source.id()).state()); }
                catch (ApiException missing) { gone = true; }
            }
            return gone ? new Source(source.id(),source.title(),"",source.revision(),"",true) : source;
        }).toList();
    }

    private Grade evaluate(Slot slot, List<Turn> turns, boolean live) {
        return slot.snapshot() == null ? grading.evaluate(question(slot),turns,live,true)
                : grading.evaluate(question(slot),turns,live,sources(slot));
    }

    private Result display(Slot slot, Grade grade, boolean historical) {
        return slot.snapshot() == null ? grading.display(question(slot),grade,historical)
                : grading.display(question(slot),grade,false,sources(slot));
    }

    private Explanation explanation(Slot slot) {
        if (slot.snapshot() == null) return bank.explain(question(slot));
        var body = question(slot).body();
        return new Explanation(body.reference(),body.items().stream().map(Item::point).toList(),sources(slot));
    }

    private Grade tryGrade(Slot slot, boolean live) {
        try { return evaluate(slot, slot.turns(), live); }
        catch (ApiException unavailable) { return null; }
    }

    private void saveGrade(Session s, Grade grade) {
        var slot = s.current();
        Question q = question(slot);
        Set<Integer> asked = slot.answers().stream().map(Answer::target).filter(Objects::nonNull).collect(Collectors.toSet());
        Next follow = null;
        if (slot.answers().size() <= s.followLimit()) {
            follow = GradingService.next(q,grade,asked);
            if (follow!=null && follow.trigger().isBlank()) {
                follow = new Next(follow.index(),follow.question(),slot.turns().getLast().answer());
            }
            if (slot.snapshot()==null && grade==null && q.invalidItems().isEmpty() && bank.sources(q).stream().noneMatch(Source::withdrawn)) {
                // With no reliable model judgment use a reviewed clarification, without inventing a score.
                for (int i = 0; i<q.body().items().size(); i++) {
                    if (asked.contains(i)) continue;
                    Item it = q.body().items().get(i);
                    if (slot.turns().stream().noneMatch(t -> t.answer().contains(it.point()))) {
                        follow = new Next(i,it.followUp(),slot.turns().getLast().answer());
                        break;
                    }
                }
            }
        }
        var updated = slot.assessed(grade,follow);
        if (follow!=null) store.save(s,"QUESTION",s.positionNo(),replace(s,s.positionNo(),updated),s.background());
        else completeQuestion(s,updated);
    }

    private void completeQuestion(Session s, Slot slot) {
        if (s.guided() && !slot.skipped())
            store.save(s,"FEEDBACK",s.positionNo(),replace(s,s.positionNo(),slot),s.background());
        else advance(s,slot);
    }

    private void advance(Session s, Slot updated) {
        boolean last = s.positionNo()+1 == s.plan().size();
        store.save(s,last ? "FINISHED" : "QUESTION",last ? s.positionNo() : s.positionNo()+1,
                replace(s,s.positionNo(),updated),s.background());
    }

    private List<Slot> replace(Session s,int index,Slot value) {
        var plan = new ArrayList<>(s.plan());
        plan.set(index,value);
        return plan;
    }

    private Entry entry(Session s, Slot slot) {
        var q = question(slot);
        String outcome = slot.skipped() ? "已跳过" : slot.answers().isEmpty() ? "未考查" :
                slot.pending() ? "待评价" : "已作答";
        boolean old = slot.snapshot()==null && s.finished() && bank.beforeCorrection(q,s.finishedAt());
        var result = display(slot,slot.grade(),old);
        var initialGrade = slot.firstGrade() == null ? slot.retrospective() : slot.firstGrade();
        var initial = slot.turns().size() == 1 ? result : display(slot,initialGrade,old);
        var earlier = slot.rehearsals().stream().map(r ->
                new Previous(r.answers(),display(slot,r.grade(),old),r.usedHint())).toList();
        String correction = "DISABLED".equals(q.state()) ? q.reviewNote() : "";
        return new Entry(q.summary(),slot.topic(),slot.answers(),outcome,result,
                slot.answers().isEmpty() ? null : explanation(slot), correction,initial,slot.usedHint(),earlier,slot.retrospective() != null,
                slot.snapshot()==null ? "BANK" : slot.snapshot().origin(),
                slot.snapshot()==null ? "" : slot.snapshot().notice());
    }

    public Report report(long user,long id) {
        var s = store.get(user,id,false);
        if (!s.finished()) throw ApiException.conflict("面试结束后才可查看报告");
        List<Entry> entries = new ArrayList<>();
        Map<String,TopicScore> scores = new LinkedHashMap<>();
        for (Slot slot : s.plan()) {
            var entry = entry(s,slot);
            var result = entry.result();
            entries.add(entry);
            var prev = scores.getOrDefault(slot.topic(),new TopicScore(slot.topic(),0,0,0,0));
            scores.put(slot.topic(),new TopicScore(slot.topic(),prev.score()+(result==null ? 0 : result.score()),
                    prev.max()+(result==null ? 0 : result.max()),prev.assessed()+(result==null ? 0 : result.assessed()),
                    prev.applicable()+(slot.turns().isEmpty() ? 0 : entry.explanation().points().size())));
        }
        return new Report(card(s),s.background(),entries,List.copyOf(scores.values()));
    }

    public Report retry(long user,long id,int index) {
        Session s = store.get(user,id,false);
        if (!s.finished() || index<0 || index>=s.plan().size()) throw ApiException.bad("请选择已结束的面试题");
        Slot slot = s.plan().get(index);
        if (!slot.pending()) return report(user,id);
        Grade grade = evaluate(slot, slot.turns(), false);
        tx.executeWithoutResult(status -> {
            Session latest = store.get(user,id,true);
            if (!latest.plan().get(index).pending()) return;
            var replacement = slot.assessed(grade,null);
            store.save(latest,"FINISHED",latest.positionNo(),replace(latest,index,replacement),latest.background());
        });
        return report(user,id);
    }

    /** Assess only the original answer, never showing the model the follow-ups or the final score. */
    public Report retryInitial(long user, long id, int index) {
        Session s = store.get(user,id,false);
        if (!s.finished() || index < 0 || index >= s.plan().size()) throw ApiException.bad("请选择已结束的面试题");
        Slot slot = s.plan().get(index);
        if (slot.firstGrade() != null || slot.retrospective() != null) return report(user,id);
        if (slot.turns().size() < 2 || slot.pending() || slot.grade() == null)
            throw ApiException.bad("请先完成含补答的最终评价");
        Grade initial = evaluate(slot,List.of(slot.turns().getFirst()),false);
        if (initial.items().stream().allMatch(m -> "待核查".equals(m.status())))
            throw ApiException.conflict("未获得有效的初答评价，已保留最终评分");
        tx.executeWithoutResult(status -> {
            Session latest = store.get(user,id,true);
            Slot current = latest.plan().get(index);
            if (current.firstGrade() != null || current.retrospective() != null) return;
            store.save(latest,"FINISHED",latest.positionNo(),
                    replace(latest,index,current.withRetrospective(initial)),latest.background());
        });
        return report(user,id);
    }

    public Summary assign(long user,long id,int index) {
        var s = store.get(user,id,false);
        if (!s.finished() || index<0 || index>=s.plan().size()) throw ApiException.bad("请选择报告中的有效题目");
        var q = question(s.plan().get(index));
        var same = bank.catalog().stream().filter(t -> t.topicId()==q.topicId() && t.concept().equals(q.concept())).toList();
        if (same.isEmpty()) throw ApiException.bad("该考点暂时没有可用题目");
        var chosen = same.stream().filter(t -> !t.family().equals(q.family())).findFirst().orElse(same.getFirst());
        progress.assign(user,chosen.family(),id);
        return chosen;
    }

    public void removeProfile(long user, boolean clearSnapshots) {
        tx.executeWithoutResult(status -> {
            db.sql("DELETE FROM project_profile WHERE user_id=?").param(user).update();
            if (!clearSnapshots) return;
            for (var card : store.list(user)) {
                var s = store.get(user,card.id(),true);
                if (s.background().project().isBlank()) continue;
                if (s.processing() && !expired(s)) throw ApiException.conflict("面试正在处理回答，请稍后清理快照");
                if (s.isCoaching()) {
                    store.delete(user,s.id());
                    continue;
                }
                store.save(s,s.stage().equals("PROJECT") || s.projectThinking() ? "QUESTION" : s.stage(),s.positionNo(),s.plan(),
                        new Background("",null,"",null));
            }
        });
    }
}
