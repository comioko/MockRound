package cn.mockround.ai;

import cn.mockround.bank.Bank.*;
import cn.mockround.bank.BankService;
import cn.mockround.common.ApiException;
import org.springframework.stereotype.Service;

import java.util.*;
import static cn.mockround.ai.Evaluation.*;

@Service
public class GradingService {
    private final BankService bank;
    private final PassageSearch search;
    private final ModelClient model;

    public GradingService(BankService bank, PassageSearch search, ModelClient model) {
        this.bank = bank;
        this.search = search;
        this.model = model;
    }

    private static final String SYSTEM = """
            依据 rubric 和 reference 给学生逐项评分。turns 是同一道题的初答与补答，逐项合并，重复内容只算一次。
            允许等价表达。发生明确纠正时采用纠正后的答案。评分项提供的依据 quote 优先，supplements 只能补充。
            参考答案可能有误；若与依据矛盾或依据不足则用待核查，不强行按参考答案判断学生错误。
            每项只能返回一次，index、turn 从 0 开始。status 必须为 已覆盖、部分覆盖、有误、未提及、待核查 之一。
            已覆盖给该项满分，部分覆盖为 0 和满分之间的 0.5 倍数，有误/未提及/待核查给 0 分。依据不足时用待核查。
            evidence 必须复制 turns[turn].answer 中的一段连续原话，不省略，不改写。未提及则 evidence 为空，turn=-1。
            reason 用一句中文说明判断。extra=0 代表未使用补充资料，若使用则是 supplements 下标加一。
            遗漏请追问缺失条件，有误则澄清判断依据，question 是简短自然的追问，不能透露答案，已覆盖时留空。
            仅返回 {"items":[{"index":0,"status":"已覆盖","score":1,"evidence":"原话","turn":0,"reason":"理由","extra":0,"question":""}],"advice":"一句可操作的改进建议"}。
            """;

    public Grade evaluate(Question q, List<Turn> turns, boolean live, boolean retrieval) {
        var sources = bank.sources(q);
        var passages = retrieval ? search.retrieve(q,turns.getLast().answer()) : List.<PassageSearch.Passage>of();
        return evaluate(q, turns, live, sources, passages);
    }

    /** Session snapshots use their frozen rubric and evidence, without bank retrieval. */
    public Grade evaluate(Question q, List<Turn> turns, boolean live, List<Source> sources) {
        return evaluate(q, turns, live, sources, List.of());
    }

    private Grade evaluate(Question q, List<Turn> turns, boolean live, List<Source> sources,
                           List<PassageSearch.Passage> passages) {
        if (sources.stream().anyMatch(Source::withdrawn)) throw ApiException.bad("评分资料已撤回，等待管理员复核");
        List<Object> rubric = new ArrayList<>();
        for (int n = 0; n < q.body().items().size(); n++) {
            Item item = q.body().items().get(n);
            rubric.add(Map.of("index", n, "point", item.point(), "max", item.max(), "grading", item.grading(),
                    "mistake", item.mistake(), "quote", item.quote()));
        }
        var result = model.request(live ? "面试追问与评价" : "答题评价", SYSTEM,
                Map.of("prompt", q.prompt(), "turns",turns, "rubric",rubric,
                        "reference", q.body().reference(), "supplements", passages), Judgment.class,live);
        if (result == null) throw ApiException.conflict("暂未获得有效评价，已保留回答");
        return validate(q.body().items(), turns, result, passages);
    }

    static Grade validate(List<Item> items, List<Turn> turns, Judgment judgment, List<PassageSearch.Passage> passages) {
        List<Line> lines = new ArrayList<>();
        var values = judgment == null || judgment.items() == null ? List.<Decision>of() : judgment.items();
        for (int i = 0; i < items.size(); i++) {
            int target = i;
            var decisions = values.stream().filter(d -> d != null && d.index() == target).toList();
            Decision d = decisions.size() == 1 ? decisions.getFirst() : null;
            if (d == null || !valid(d, items.get(i).max(), turns, passages.size())) {
                lines.add(new Line(i, "待核查", 0, "", -1, "返回的分数或原话无法核对，暂不计分。", null, "", ""));
                continue;
            }
            var extra = d.extra() == 0 ? null : passages.get(d.extra() - 1);
            lines.add(new Line(i, d.status(), d.score(), trim(d.evidence(), 4000),
                    blank(d.evidence()) ? -1 : d.turn(), trim(d.reason(), 600),
                    extra == null ? null : extra.materialId(), extra == null ? "" : extra.text(), trim(d.question(),180)));
        }
        return new Grade(lines,trim(judgment == null ? "未获得可核对的模型评价。" : judgment.advice(),1000));
    }

    private static boolean valid(Decision d, double max, List<Turn> turns, int extraCount) {
        if (d.extra() < 0 || d.extra() > extraCount || blank(d.reason()) || blank(d.status())) return false;
        if (!Double.isFinite(d.score()) || Math.rint(d.score()*2) != d.score()*2) return false;
        if (Set.of("未提及","待核查").contains(d.status())) return d.score() == 0 && blank(d.evidence());
        if (d.turn() < 0 || d.turn() >= turns.size() || blank(d.evidence())
                || !turns.get(d.turn()).answer().contains(d.evidence())) return false;
        return switch (d.status()) {
            case "已覆盖" -> d.score() == max;
            case "部分覆盖" -> d.score() > 0 && d.score() < max;
            case "有误" -> d.score() == 0;
            default -> false;
        };
    }

    public static Next next(Question q, Grade grade, Set<Integer> asked) {
        if (grade == null) return null;
        for (String status : List.of("有误", "部分覆盖", "未提及")) {
            for (var line : grade.items()) {
                int i = line.index();
                if (!status.equals(line.status()) || asked.contains(i) || q.invalidItems().contains(i)) continue;
                Item item = q.body().items().get(i);
                String approved = "有误".equals(status) ? item.clarify() : item.followUp();
                String question = blank(line.question()) || !line.question().matches(".*[？?]$")
                        || line.question().contains(item.point()) ? approved : line.question();
                return new Next(i, question, line.evidence());
            }
        }
        return null;
    }

    public Result display(Question q, Grade grade, boolean historical) {
        return display(q, grade, historical, bank.sources(q));
    }

    public Result display(Question q, Grade grade, boolean historical, List<Source> sources) {
        if (grade == null) return null;
        var marks = new ArrayList<Mark>();
        double score = 0, max = 0;
        int count = 0;
        for (var line : grade.items()) {
            int index = line.index();
            var item = q.body().items().get(index);
            Source source = sources.get(index);
            boolean invalid = !historical && (q.invalidItems().contains(index) || source.withdrawn());
            String status = invalid ? "待核查" : line.status();
            Source extra = null;
            if (line.extraId() != null) {
                var m = bank.material(line.extraId());
                boolean gone = "WITHDRAWN".equals(m.state());
                extra = new Source(m.id(),m.title(),gone ? "" : m.url(),m.revision(),gone ? "" : line.extraQuote(),gone);
            }
            if (!"待核查".equals(status)) {
                score += line.score();
                max += item.max();
                count++;
            }
            marks.add(new Mark(index,item.point(),status,invalid ? 0 : line.score(),item.max(),line.evidence(),
                    line.turn(),invalid ? "评分依据有变更，此项待核查。" : line.reason(),source,extra));
        }
        return new Result(marks,score,max,count,grade.advice());
    }

    private static boolean blank(String s) { return s == null || s.isBlank(); }
    private static String trim(String s,int max) { return s == null ? "" : s.substring(0, Math.min(max,s.length())).strip(); }
}
