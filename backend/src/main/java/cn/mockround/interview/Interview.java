package cn.mockround.interview;

import cn.mockround.ai.Evaluation.*;
import cn.mockround.bank.Bank.*;
import java.time.LocalDateTime;
import java.util.*;

public final class Interview {
    private Interview() {}

    public record Start(String direction, String difficulty, int count, int followLimit,
                        String project, List<Long> topicIds, List<InterviewPlanner.Focus> targets, boolean guided,
                        String questionMode, String jobDescription) {
        public Start(String direction, String difficulty, int count, int followLimit, String project, List<Long> topicIds,
                     List<InterviewPlanner.Focus> targets, boolean guided) {
            this(direction, difficulty, count, followLimit, project, topicIds, targets, guided, "BANK", "");
        }
        public Start(String direction, String difficulty, int count, int followLimit, String project, List<Long> topicIds,
                     List<InterviewPlanner.Focus> targets) {
            this(direction, difficulty, count, followLimit, project, topicIds, targets, false);
        }
        public Start(String direction, String difficulty, int count, int followLimit, String project, List<Long> topicIds) {
            this(direction, difficulty, count, followLimit, project, topicIds, null);
        }
        public boolean tailored() { return targets != null; }
        public boolean dynamic() { return "AI".equals(questionMode); }
    }
    public record Submit(UUID roundId, String action, String text, String inputMode, boolean usedHint) {
        public Submit(UUID roundId, String action, String text, String inputMode) {
            this(roundId, action, text, inputMode, false);
        }
    }
    public record Answer(String roundId, String question, String text, String inputMode,
                         Integer target, String trigger, boolean skipped) {}
    public record Background(String project, Answer intro, String projectPrompt, Answer projectAnswer,
                             Coaching.State coaching, ProjectDialogue.State projectDialogue) {
        public Background(String project, Answer intro, String projectPrompt, Answer projectAnswer) {
            this(project, intro, projectPrompt, projectAnswer, null, null);
        }
        public Background(String project, Answer intro, String projectPrompt, Answer projectAnswer,
                          Coaching.State coaching) {
            this(project, intro, projectPrompt, projectAnswer, coaching, null);
        }
        public Background withCoaching(Coaching.State state) {
            return new Background(project, intro, projectPrompt, projectAnswer, state, projectDialogue);
        }
        public Background withIntro(Answer answer) {
            return new Background(project, answer, projectPrompt, projectAnswer, coaching, projectDialogue);
        }
        /** Legacy sessions kept only the first project answer. Preserve it when resuming or reviewing. */
        public ProjectDialogue.State projectState() {
            if (projectDialogue != null) return projectDialogue;
            return projectAnswer == null ? new ProjectDialogue.State(List.of(), projectPrompt, "", "") :
                    new ProjectDialogue.State(List.of(projectAnswer), "", "", "COMPLETE");
        }
        public Background withProjectDialogue(ProjectDialogue.State state) {
            return new Background(project, intro, projectPrompt,
                    state.answers().isEmpty() ? null : state.answers().getFirst(), coaching, state);
        }
    }
    public record Rehearsal(List<Answer> answers, Grade grade, boolean usedHint, Grade firstGrade) {}
    public record Previous(List<Answer> answers, Result result, boolean usedHint) {}
    public record Snapshot(Question question, List<Source> sources, String origin, String notice) {
        public Snapshot { sources = List.copyOf(sources); }
    }
    public record Slot(long questionId, String topic, List<Answer> answers, Next follow, Grade grade,
                       boolean skipped, boolean done, boolean pending, Grade firstGrade, boolean usedHint,
                       List<Rehearsal> rehearsals, Grade retrospective, Snapshot snapshot) {
        public Slot(long questionId, String topic, List<Answer> answers, Next follow, Grade grade,
                    boolean skipped, boolean done, boolean pending, Grade firstGrade, boolean usedHint,
                    List<Rehearsal> rehearsals, Grade retrospective) {
            this(questionId, topic, answers, follow, grade, skipped, done, pending, firstGrade, usedHint,
                    rehearsals, retrospective, null);
        }
        public Slot {
            // Sessions created before guided practice have no rehearsal field.
            rehearsals = rehearsals == null ? List.of() : List.copyOf(rehearsals);
        }
        public static Slot question(long id, String topic) {
            return new Slot(id, topic, List.of(), null, null, false, false, false, null, false, List.of(), null);
        }
        public static Slot generated(Snapshot snapshot, String topic) {
            return question(0, topic).withSnapshot(snapshot);
        }
        public Slot withSnapshot(Snapshot value) {
            return new Slot(questionId, topic, answers, follow, grade, skipped, done, pending, firstGrade, usedHint,
                    rehearsals, retrospective, value);
        }
        public Slot add(Answer a, boolean hint) {
            var updated = new ArrayList<>(answers);
            updated.add(a);
            return new Slot(questionId, topic, updated, null, grade, a.skipped() && answers.isEmpty(), a.skipped(),
                    !a.skipped() || pending, answers.size() == 1 ? grade : firstGrade, usedHint || hint, rehearsals, null, snapshot);
        }
        public Slot assessed(Grade result, Next next) {
            return new Slot(questionId, topic, answers, next, result, false, next == null, result == null,
                    firstGrade, usedHint, rehearsals, retrospective, snapshot);
        }
        public Slot repeat() {
            var earlier = new ArrayList<>(rehearsals);
            earlier.add(new Rehearsal(answers, grade, usedHint, firstGrade));
            return new Slot(questionId, topic, List.of(), null, null, false, false, false, null, false, earlier, null, snapshot);
        }
        public boolean awaitingRepeat() {
            return answers.isEmpty() && !rehearsals.isEmpty();
        }
        /** Opening a retry is not a submission. Preserve the previous confirmed answer until then. */
        public Slot lastSubmitted() {
            if (!awaitingRepeat()) return this;
            var last = rehearsals.getLast();
            return new Slot(questionId, topic, last.answers(), null, last.grade(), false, true, last.grade() == null,
                    last.firstGrade(), last.usedHint(), rehearsals.subList(0, rehearsals.size() - 1), null, snapshot);
        }
        public Slot withRetrospective(Grade initial) {
            return new Slot(questionId, topic, answers, follow, grade, skipped, done, pending,
                    firstGrade, usedHint, rehearsals, initial, snapshot);
        }
        public List<Turn> turns() {
            return answers.stream().filter(a -> !a.skipped()).map(a -> new Turn(a.question(),a.text())).toList();
        }
    }

    public record Session(long id, long userId, String direction, String difficulty, int followLimit,
                          String stage, String roundId, int positionNo, List<Slot> plan, Background background,
                          LocalDateTime createdAt, LocalDateTime updatedAt, LocalDateTime finishedAt, boolean tailored,
                          boolean guided, String kind) {
        public boolean isCoaching() { return !"TECH".equals(kind); }
        public boolean finished() { return "FINISHED".equals(stage); }
        public boolean projectThinking() { return "PROJECT_THINKING".equals(stage); }
        public boolean processing() { return "GRADING".equals(stage) || "COMMENTING".equals(stage) || projectThinking(); }
        public Slot current() { return plan.get(positionNo); }
    }

    public record Card(long id, String direction, String difficulty, String stage, int count, int answered,
                       int followUps, boolean hasProject, LocalDateTime createdAt, LocalDateTime finishedAt, boolean tailored,
                       boolean guided, String kind, int followLimit, String questionMode) {}
    public record Screen(Card session, String roundId, int position, String prompt, String topic,
                         int followNumber, boolean recoverable, List<Answer> transcript, String hint, Entry feedback,
                         boolean preset, boolean awaitingRepeat) {}
    public record Entry(Summary question, String topic, List<Answer> answers, String outcome,
                        Result result, Explanation explanation, String correction, Result initial,
                        boolean usedHint, List<Previous> previous, boolean initialRetried,
                        String questionOrigin, String generationNotice) {}
    public record TopicScore(String name, double score, double max, int assessed, int applicable) {}
    public record Report(Card session, Background background, List<Entry> entries, List<TopicScore> topics) {}

    public static final String INTRO = "欢迎来到模拟面试。请先用一分钟做个自我介绍，谈谈你的技术方向和最近参与的一个项目。";
    public static final String END = "本次面试到这里就结束了，感谢你的回答。你可以查看逐题反馈，选择想要继续练习的知识点。";
}
