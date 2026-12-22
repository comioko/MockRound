package cn.mockround.bank;

import cn.mockround.common.ApiException;
import static cn.mockround.bank.Bank.*;

import java.net.URI;
import java.util.*;

public final class BankValidator {
    private BankValidator() {}

    public static void text(String s, int max, String label) {
        if (s == null || s.isBlank() || s.length() > max) throw ApiException.bad(label + "不能为空，最多 " + max + " 字");
    }

    public static void url(String raw) {
        if (raw.isBlank()) return;
        try {
            URI uri = URI.create(raw);
            if ("https".equalsIgnoreCase(uri.getScheme()) && uri.getHost() != null && uri.getUserInfo() == null) return;
        } catch (IllegalArgumentException ignored) { }
        throw ApiException.bad("来源链接请使用完整的 HTTPS 地址");
    }

    public static void draft(Draft d, Map<Long, Material> materials, boolean publish) {
        text(d.concept(), 80, "知识点");
        text(d.kind(), 24, "题型");
        text(d.prompt(), 4000, "题干");
        if (!Set.of("基础","进阶","挑战").contains(Objects.toString(d.difficulty(), "")))
            throw ApiException.bad("请选择有效难度");
        Body b = d.body();
        if (b == null || b.items() == null || b.items().isEmpty() || b.items().size() > 12)
            throw ApiException.bad("每题需要 1 至 12 个评分项");
        text(b.reference(), 8000, "参考答案");
        text(b.origin(), 500, "题目来源");
        text(b.hint(), 500, "提示");
        Set<String> points = new HashSet<>();
        for (Item i : b.items()) {
            if (i == null) throw ApiException.bad("评分项不完整");
            text(i.point(), 500, "评分要点");
            if (!points.add(i.point().strip())) throw ApiException.bad("评分要点不能重复");
            text(i.grading(), 500, "给分条件");
            text(i.mistake(), 500, "典型错误");
            text(i.followUp(), 300, "遗漏追问");
            text(i.clarify(), 300, "错误澄清");
            text(i.quote(), 1200, "依据片段");
            if (!Double.isFinite(i.max()) || i.max() <= 0 || i.max() > 100 || i.max()*2 != Math.rint(i.max()*2))
                throw ApiException.bad("分值必须为 0.5 的正整数倍且不超过 100");
            Material m = materials.get(i.materialId());
            if (m == null || !"ACTIVE".equals(m.state()) || !m.content().contains(i.quote()))
                throw ApiException.bad("评分依据无法定位，请从当前可用的资料中选取原文");
        }
        if (b.trials() == null || b.trials().size() > 3) throw ApiException.bad("试评样例格式有误");
        if (publish) validateTrials(b);
    }

    static void validateTrials(Body body) {
        var expected = new HashSet<>(List.of("完整","部分正确","典型错误"));
        for (Trial trial : body.trials()) {
            if (trial == null || !expected.remove(trial.type())) throw ApiException.bad("试评样例类型缺失或重复");
            text(trial.answer(), 4000, "试评回答");
            text(trial.reason(), 2000, "预期理由");
            text(trial.next(), 500, "预期追问或转题条件");
            if (trial.scores() == null || trial.scores().size() != body.items().size())
                throw ApiException.bad("试评需要给出每项预期分数");
            double total = 0;
            for (int n = 0; n < trial.scores().size(); n++) {
                var s = trial.scores().get(n);
                if (s == null || !Double.isFinite(s) || s < 0 || s > body.items().get(n).max() || s*2 != Math.rint(s*2))
                    throw ApiException.bad("试评分数超出范围或不符合 0.5 分步长");
                total += s;
            }
            if ("完整".equals(trial.type()) && total != body.total()) throw ApiException.bad("完整样例应覆盖所有评分项");
            if ("部分正确".equals(trial.type()) && (total == 0 || total == body.total())) throw ApiException.bad("部分正确样例应介于零分与满分之间");
            if ("典型错误".equals(trial.type()) && total == body.total()) throw ApiException.bad("典型错误样例不能为满分");
        }
        if (!expected.isEmpty()) throw ApiException.bad("发布前需要完整、部分正确和典型错误三份人工标注样例");
    }
}
