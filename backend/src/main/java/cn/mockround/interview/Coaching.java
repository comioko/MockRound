package cn.mockround.interview;

import cn.mockround.ai.ModelClient;
import cn.mockround.bank.BankService;
import cn.mockround.bank.BankValidator;
import cn.mockround.common.ApiException;
import org.springframework.stereotype.Service;

import java.util.*;
import static cn.mockround.interview.Interview.*;

/** One open-ended question and up to two follow-ups. No technical rubric or invented numerical score. */
@Service
public class Coaching {
    public record Config(String kind, String direction, boolean guided, int followLimit, String project) {}
    public record Feedback(String quote, String strength, String gap, String advice, boolean selfCheck) {}
    public record State(List<Answer> answers, String prompt, String trigger, boolean preset, Feedback feedback) {
        State answer(Submit input, String id) {
            var turns = new ArrayList<>(answers);
            boolean skip = "SKIP".equals(input.action());
            turns.add(new Answer(id, prompt, skip ? "" : input.text().strip(), skip ? "SKIP" : input.inputMode(),
                    null, trigger, skip));
            return new State(turns, "", "", false, null);
        }
        boolean hasAnswer() { return answers.stream().anyMatch(a -> !a.skipped()); }
        State reviewed(Feedback feedback) { return new State(answers, "", "", false, feedback); }
    }

    record Probe(String quote, String question) {}
    record Comment(String quote, String strength, String gap, String advice) {}
    record Template(String title, String question, String hint, String first, String second, String checklist) {}

    private static final Map<String, Template> TEMPLATES = Map.of(
        "PROJECT", new Template("项目深挖", "请介绍一个你亲自参与的项目。你负责什么，做过哪个关键的技术选择？",
                "项目要解决什么问题？说清你负责的模块、方案取舍，以及如何验证结果。",
                "请选一个你亲自做过的技术决定，比较当时的两个方案。你为什么这样选？",
                "你如何验证这个方案解决了原来的问题？可以举一个实际测试场景吗？",
                "是否明确了个人职责、替代方案和验证方法？没有测量数据时，说明如何验证，不要编造指标。"),
        "INTRO", new Template("自我介绍", "请用一分钟介绍自己，结合目标岗位，分享一段能体现你能力的经历。",
                "用一句话交代方向，选一段相关经历，说出自己做了什么、取得什么结果，最后回到岗位。",
                "刚才提到的经历中，哪件事最能说明你能胜任这个岗位？",
                "如果把开场缩短到三十秒，你会保留哪个具体成果，为什么？",
                "是否用具体经历支撑了自己的能力？删去无关背景，把最匹配岗位的行动放在开头。"),
        "BEHAVIOR", new Template("综合素质", "请讲一次你和同伴对项目方案意见不一致的经历。你是怎样处理的？",
                "按情境、任务、行动、结果组织回答。用自己的实际行动说明协作方式。",
                "当时你具体做了什么来理解对方的顾虑，并推动达成共识？",
                "最后团队如何验证决定是否有效？如果重来，你会调整什么？",
                "是否讲清了分歧的原因、自己采取的行动、团队结果以及下一次会如何改进？")
    );

    private final BankService bank;
    private final ModelClient model;
    private final DynamicQuestions dynamic;
    public Coaching(BankService bank, ModelClient model, DynamicQuestions dynamic) {
        this.bank = bank; this.model = model; this.dynamic = dynamic;
    }

    Background start(Config config) {
        Template template = TEMPLATES.get(Objects.toString(config.kind(), ""));
        if (template == null) throw ApiException.bad("请选择陪练类型");
        BankValidator.text(config.direction(),40,"求职方向");
        if (bank.topics().stream().noneMatch(t -> t.supports(config.direction()))
                && dynamic.tracks().stream().noneMatch(t -> t.direction().equals(config.direction())))
            throw ApiException.bad("请选择已有方向");
        if (config.followLimit() < 0 || config.followLimit() > 2) throw ApiException.bad("最多追问两次");
        String project = "PROJECT".equals(config.kind()) ? Objects.toString(config.project(), "").strip() : "";
        if (project.length() > 4000) throw ApiException.bad("项目经历最多 4000 字");
        String opening = project.isEmpty() ? template.question() :
                "请结合你确认的项目经历，讲一讲你负责的模块、遇到的技术难点，以及你最终采用的方案。";
        return new Background(project,null,"",null,new State(List.of(),opening,"",false,null));
    }

    String title(Session s) { return TEMPLATES.get(s.kind()).title(); }
    String hint(Session s) { return TEMPLATES.get(s.kind()).hint(); }

    private Map<String, Object> context(Session s) {
        var turns = s.background().coaching().answers().stream().filter(a -> !a.skipped())
                .map(a -> Map.of("question",a.question(),"answer",a.text())).toList();
        return Map.of("type",title(s),"direction",s.direction(),"project",s.background().project(),
                "outline",hint(s),"turns",turns);
    }

    private static boolean valid(String s, int limit) {
        return s != null && !s.isBlank() && s.length() <= limit;
    }

    private static final String PROBE_RULES = """
            你正在进行一次专项口语训练。只根据已确认的回答，围绕训练主题追问一个还没有说清楚的具体细节。
            优先问个人贡献、技术取舍、验证方法或真实行动。不要假设没说过的技术、数据和结果，不重复已有问题。
            quote 必须逐字引用最后一条 answer 内连续的一小段。不要索要身份、联系方式或其他隐私。
            只返回 {"quote":"最多100字的原话","question":"不超过120字的中文追问，以问号结尾？"}。
            """;
    private static final String COMMENT_RULES = """
            依据训练主题、提纲和已确认的口头回答点评表达，项目资料只作背景，不可当作学生已经说过的话。
            quote 必须逐字摘录某一条 answer 的连续原话。点评已有信息、尚缺的具体证据，并给出下一次可执行的建议。
            回答不足时如实说明，不虚构经历、性能数字或成绩，不打技术分，不评判人格，不索要隐私。
            每条点评限100字。仅返回 {"quote":"不超过120字的原话","strength":"已表达的内容","gap":"尚待说明","advice":"下一步"}。
            """;

    /** Only the caller holding the same processing round may persist this result. */
    State next(Session s, boolean modelAllowed) {
        State current = s.background().coaching();
        var last = current.answers().getLast();
        if (!current.hasAnswer()) return current;
        if ("COMMENTING".equals(s.stage()) || last.skipped() || current.answers().size() > s.followLimit())
            return current.reviewed(review(s,modelAllowed));
        if (modelAllowed && model.configured()) {
            try {
                Probe p = model.request("陪练追问",PROBE_RULES,context(s),Probe.class,true);
                if (p != null && valid(p.quote(),100) && last.text().contains(p.quote())
                        && valid(p.question(),120) && p.question().matches(".*[？?]$")
                        && current.answers().stream().noneMatch(a -> a.question().equals(p.question())))
                    return new State(current.answers(),p.question(),p.quote(),false,null);
            } catch (ApiException ignored) { }
        }
        var t = TEMPLATES.get(s.kind());
        return new State(current.answers(),current.answers().size() == 1 ? t.first() : t.second(),"",true,null);
    }

    Feedback review(Session s, boolean modelAllowed) {
        var turns = s.background().coaching().answers();
        if (modelAllowed && model.configured()) {
            try {
                Comment c = model.request("陪练反馈",COMMENT_RULES,context(s),Comment.class,true);
                if (c != null && valid(c.quote(),120) && valid(c.strength(),300)
                        && valid(c.gap(),300) && valid(c.advice(),300)
                        && turns.stream().anyMatch(a -> !a.skipped() && a.text().contains(c.quote())))
                    return new Feedback(c.quote(),c.strength(),c.gap(),c.advice(),false);
            } catch (ApiException ignored) { }
        }
        return new Feedback("","","",TEMPLATES.get(s.kind()).checklist(),true);
    }
}
