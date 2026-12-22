package cn.mockround.bank;

import cn.mockround.ai.*;
import cn.mockround.ai.Evaluation.*;
import cn.mockround.common.ApiException;
import org.springframework.web.bind.annotation.*;

import java.util.*;
import static cn.mockround.bank.Bank.*;

@RestController
@RequestMapping("/api/admin")
public class AuthoringController {
    private final BankService bank;
    private final ArticleReader reader;
    private final ModelClient model;
    private final GradingService grading;

    public AuthoringController(BankService bank, ArticleReader reader, ModelClient model, GradingService grading) {
        this.bank = bank;
        this.reader = reader;
        this.model = model;
        this.grading = grading;
    }

    public record Link(String url) {}
    public record Request(long materialId, long topicId, String excerpt, String concept, String difficulty,
                          String kind, int count, String avoid) {}
    record ProposedItem(String point,String grading,String mistake,String followUp,String clarify,String quote) {}
    record Proposed(String prompt,String reference,String hint,List<ProposedItem> items) {}
    record Generated(List<Proposed> drafts,String reason) {}
    public record Preview(List<Draft> drafts,String reason) {}
    public record TestAnswer(String answer,boolean retrieval) {}
    public record TrialResult(Result result,Next next,long elapsedMs) {}

    @PostMapping("/materials/preview")
    ArticleReader.Article preview(@RequestBody Link body) { return reader.fetch(body.url()); }

    @PostMapping("/questions/generate")
    Preview generate(@RequestBody Request req) {
        var m = bank.material(req.materialId());
        if (!"ACTIVE".equals(m.state())) throw ApiException.bad("请选择当前有效的资料版本");
        BankValidator.text(req.excerpt(),8000,"出题片段");
        if (!m.content().contains(req.excerpt())) throw ApiException.bad("出题片段必须为资料中的连续原文");
        BankValidator.text(req.concept(),80,"目标知识点");
        BankValidator.text(req.kind(),24,"题型");
        if (req.count()<1 || req.count()>5) throw ApiException.bad("每批支持 1 至 5 题");
        if (!List.of("基础","进阶","挑战").contains(Objects.toString(req.difficulty(),"")))
            throw ApiException.bad("请选择难度");
        var topic = bank.topic(req.topicId());
        var generated = model.request("辅助编题","""
                只根据 excerpt 为计算机类学生编写 count 道适合口头面试的不同技术题，避开 avoid 中已有的题目。
                不补充片段外的技术结论。资料不足则减少数量并用 reason 说明。不生成外部链接、来源标题或试评答案。
                每题给出明确条件、简洁参考答案 reference 和不泄漏答案的提示 hint，2 至 4 个相互独立的评分项，
                每项 1 分。每项给出可观测的 point、接受等价表述且说明何时得 0.5 分的 grading、一条 mistake、
                针对遗漏的 followUp 和针对误解的 clarify 问句。quote 必须逐字复制 excerpt 中支持该结论的连续原文。
                返回格式 {"drafts":[{"prompt":"题干","reference":"答案","hint":"提示","items":[{"point":"要点",
                "grading":"细则","mistake":"典型错误","followUp":"追问？","clarify":"澄清？","quote":"连续原文"}]}],"reason":""}
                """,Map.of("topic",topic.name(),"concept",req.concept(),"kind",req.kind(),"difficulty",req.difficulty(),
                        "count",req.count(),"excerpt",req.excerpt(),"avoid",Objects.toString(req.avoid(),"").lines()
                                .limit(5).map(s->s.substring(0,Math.min(s.length(),300))).toList()),Generated.class,false);

        List<Draft> drafts = new ArrayList<>();
        var seen = new HashSet<String>();
        for (var proposed : generated.drafts()==null ? List.<Proposed>of() : generated.drafts()) {
            if (drafts.size()>=req.count()) break;
            if (proposed==null || proposed.items()==null || proposed.items().size()<2 || !seen.add(proposed.prompt())) continue;
            var items = new ArrayList<Item>();
            for (var p : proposed.items()) {
                if (p==null || p.quote()==null || !req.excerpt().contains(p.quote())) break;
                items.add(new Item(p.point(),1,p.grading(),p.mistake(),p.followUp(),p.clarify(),m.id(),p.quote()));
            }
            if (items.size()!=proposed.items().size()) continue;
            var draft = new Draft(req.topicId(),req.concept(),req.difficulty(),req.kind(),proposed.prompt(),
                    new Body(proposed.reference(),proposed.hint(),"AI 辅助改编自「"+m.title()+"」",items,List.of()));
            try {
                BankValidator.draft(draft,Map.of(m.id(),m),false);
                drafts.add(draft);
            } catch (ApiException ignored) { /* Invalid references or incomplete items stay outside the bank. */ }
        }
        String reason = Objects.toString(generated.reason(),"");
        if (drafts.size()<req.count() && reason.isBlank()) reason="部分题目缺少可核对的资料依据，请重新选段或补充资料。";
        return new Preview(drafts,reason);
    }

    @PostMapping("/questions/{id}/trial")
    TrialResult trial(@PathVariable long id,@RequestBody TestAnswer sample) {
        BankValidator.text(sample.answer(),4000,"试评回答");
        var q = bank.get(id);
        long start = System.nanoTime();
        var grade = grading.evaluate(q,List.of(new Turn(q.prompt(),sample.answer())),false,sample.retrieval());
        return new TrialResult(grading.display(q,grade,false), GradingService.next(q,grade,Set.of()),
                (System.nanoTime()-start)/1_000_000);
    }
}
