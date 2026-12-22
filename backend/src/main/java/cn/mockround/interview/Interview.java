package cn.mockround.interview;

import cn.mockround.ai.Evaluation.*;
import cn.mockround.bank.Bank.*;
import java.time.LocalDateTime;
import java.util.*;

public final class Interview {
    private Interview() {}

    public record Start(String direction, String difficulty, int count, int followLimit,
                        String project, List<Long> topicIds, List<InterviewPlanner.Focus> targets) {
        public Start(String direction, String difficulty, int count, int followLimit, String project, List<Long> topicIds) {
            this(direction, difficulty, count, followLimit, project, topicIds, null);
        }
        public boolean tailored() { return targets != null; }
    }
    public record Submit(UUID roundId, String action, String text, String inputMode) {}
    public record Answer(String roundId, String question, String text, String inputMode,
                         Integer target, String trigger, boolean skipped) {}
    public record Background(String project, Answer intro, String projectPrompt, Answer projectAnswer) {}
    public record Slot(long questionId, String topic, List<Answer> answers, Next follow, Grade grade,
                       boolean skipped, boolean done, boolean pending) {
        public static Slot question(long id, String topic) {
            return new Slot(id, topic, List.of(), null, null, false, false, false);
        }
        public List<Turn> turns() {
            return answers.stream().filter(a -> !a.skipped()).map(a -> new Turn(a.question(),a.text())).toList();
        }
    }

    public record Session(long id, long userId, String direction, String difficulty, int followLimit,
                          String stage, String roundId, int positionNo, List<Slot> plan, Background background,
                          LocalDateTime createdAt, LocalDateTime updatedAt, LocalDateTime finishedAt, boolean tailored) {
        public boolean finished() { return "FINISHED".equals(stage); }
        public boolean processing() { return "GRADING".equals(stage); }
        public Slot current() { return plan.get(positionNo); }
    }

    public record Card(long id, String direction, String difficulty, String stage, int count, int answered,
                       int followUps, boolean hasProject, LocalDateTime createdAt, LocalDateTime finishedAt, boolean tailored) {}
    public record Screen(Card session, String roundId, int position, String prompt, String topic,
                         int followNumber, boolean recoverable, List<Answer> transcript) {}
    public record Entry(Summary question, String topic, List<Answer> answers, String outcome,
                        Result result, Explanation explanation, String correction) {}
    public record TopicScore(String name, double score, double max, int assessed, int applicable) {}
    public record Report(Card session, Background background, List<Entry> entries, List<TopicScore> topics) {}

    public static final String INTRO = "欢迎来到模拟面试。请先用一分钟做个自我介绍，谈谈你的技术方向和最近参与的一个项目。";
    public static final String END = "本次面试到这里就结束了，感谢你的回答。你可以查看逐题反馈，选择想要继续练习的知识点。";
}
