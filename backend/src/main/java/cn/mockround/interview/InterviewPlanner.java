package cn.mockround.interview;

import cn.mockround.bank.Bank.*;
import cn.mockround.bank.BankService;
import cn.mockround.bank.BankValidator;
import cn.mockround.common.ApiException;
import org.springframework.stereotype.Service;

import java.util.*;
import java.util.stream.Collectors;

import static cn.mockround.interview.Interview.*;

@Service
public class InterviewPlanner {
    private final BankService bank;

    public InterviewPlanner(BankService bank) { this.bank = bank; }

    public record Focus(long topicId, String concept) {
        static Focus of(Summary q) { return new Focus(q.topicId(), q.concept()); }
    }

    record Pool(Map<Long, String> topics, List<Summary> questions) {
        List<Focus> concepts() { return questions.stream().map(Focus::of).distinct().toList(); }
    }

    Pool pool(String direction, String difficulty, List<Long> ids) {
        BankValidator.text(direction, 40, "求职方向");
        if (!List.of("综合", "基础", "进阶", "挑战").contains(Objects.toString(difficulty, "")))
            throw ApiException.bad("面试难度无效");
        var topics = bank.topics().stream().filter(t -> t.supports(direction))
                .collect(Collectors.toMap(Topic::id, Topic::name));
        if (topics.isEmpty()) throw ApiException.bad("该方向不存在，请重新选择");
        if (ids != null && !ids.isEmpty()) {
            if (!topics.keySet().containsAll(ids)) throw ApiException.bad("所选分类不属于该方向，请重新选择");
            topics.keySet().retainAll(ids);
        }
        var available = bank.catalog().stream().filter(q -> topics.containsKey(q.topicId()))
                .filter(q -> "综合".equals(difficulty) || difficulty.equals(q.difficulty())).toList();
        return new Pool(topics, available);
    }

    /** Rebuild the pool at start so a previously previewed plan can never select a withdrawn question. */
    List<Slot> select(Start config) {
        if (config.count() < 1 || config.count() > 10) throw ApiException.bad("主问题数应为 1 至 10");
        var pool = pool(config.direction(), config.difficulty(), config.topicIds());
        var candidates = new ArrayList<>(pool.questions());
        Collections.shuffle(candidates);
        var selected = new LinkedHashSet<Summary>();
        if (config.tailored()) {
            var targets = config.targets();
            if (targets.size() != config.count() || new HashSet<>(targets).size() != targets.size())
                throw ApiException.bad("每个考点只能选一次，题量须与考点数一致");
            var index = new HashMap<Focus, Summary>();
            for (var q : candidates) index.putIfAbsent(Focus.of(q), q);
            for (var target : targets) {
                var q = index.get(target);
                if (q == null) throw ApiException.bad("所选考点没有符合条件的在用题目，请重新匹配或调整难度");
                selected.add(q);
            }
        } else {
            if (candidates.size() < config.count())
                throw ApiException.bad("仅有 " + candidates.size() + " 道可用题，请调整题量或范围");
            // Visit different topics, then different concepts, before falling back to variations.
            Set<Long> topics = new HashSet<>();
            for (var q : candidates) if (topics.add(q.topicId())) selected.add(q);
            Set<Focus> used = selected.stream().map(Focus::of).collect(Collectors.toSet());
            for (var q : candidates) if (used.add(Focus.of(q))) selected.add(q);
            selected.addAll(candidates);
        }
        return selected.stream().limit(config.count()).map(q ->
                Slot.question(q.id(), pool.topics().get(q.topicId()))).toList();
    }
}
