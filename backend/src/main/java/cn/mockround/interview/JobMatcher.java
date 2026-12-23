package cn.mockround.interview;

import cn.mockround.ai.ModelClient;
import cn.mockround.bank.BankValidator;
import cn.mockround.common.ApiException;
import cn.mockround.interview.InterviewPlanner.*;
import org.springframework.stereotype.Service;

import java.util.*;
import java.util.regex.Pattern;

@Service
public class JobMatcher {
    public record Request(String direction, String difficulty, String description, boolean localOnly, String questionMode) {
        public Request(String direction, String difficulty, String description, boolean localOnly) {
            this(direction, difficulty, description, localOnly, "BANK");
        }
    }
    public record Match(long topicId, String concept, String evidence) {}
    public record Result(List<Match> matches, List<String> gaps, boolean usedModel) {}
    record Suggestion(String quote, int number) {}
    record Extraction(List<Suggestion> skills) {}

    private final InterviewPlanner planner;
    private final ModelClient model;
    private final DynamicQuestions dynamic;

    public JobMatcher(InterviewPlanner planner, ModelClient model, DynamicQuestions dynamic) {
        this.dynamic = dynamic;
        this.planner = planner;
        this.model = model;
    }

    private static final String PROMPT = """
            提取招聘要求中的明确技术技能，逐一匹配提供的考点。每一技能仅选最相关的一项。不要从岗位名称或单独的编程语言推测具体考点。
            quote 必须是岗位描述中的连续原文，尽量短，不要包含姓名、单位、标点结尾或联系方式。
            number 必须是给出的考点序号。找不到相关考点时填 0，不要拿相邻技术替代。
            不生成题目或答案。至多二十项，返回 {"skills":[{"quote":"岗位技能原话","number":1}]}。
            """;

    // Match aliases against the current bank, including the same terms when a topic has been added later.
    private static final Map<String, List<String>> TERMS = Map.ofEntries(
            Map.entry("声明式事务", List.of("Spring 事务", "Spring事务", "@Transactional", "声明式事务")),
            Map.entry("依赖注入", List.of("依赖注入", "IoC", "Spring Boot", "SpringBoot", "Spring")),
            Map.entry("联合索引", List.of("联合索引", "MySQL 联合索引", "MySQL联合索引", "MySQL 索引", "MySQL索引", "最左前缀", "MySQL")),
            Map.entry("键的过期时间", List.of("Redis 过期策略", "Redis过期策略", "过期时间", "TTL", "Redis")),
            Map.entry("条件写入", List.of("Redis 条件写入", "Redis SETNX", "SETNX", "条件写入")),
            Map.entry("列表操作", List.of("Redis 列表", "Redis列表", "RPUSH", "LPOP")),
            Map.entry("Bean 作用域", List.of("Spring Bean 作用域", "Bean作用域")),
            Map.entry("并发任务协调", List.of("CountDownLatch")),
            Map.entry("共享计数", List.of("AtomicInteger")),
            Map.entry("HTTP 响应状态", List.of("HTTP 状态码", "HTTP状态码")),
            Map.entry("InnoDB 索引组织", List.of("MySQL InnoDB", "InnoDB", "聚簇索引")),
            Map.entry("HashMap 的键与相等性", List.of("HashMap", "Java 集合", "Java集合")),
            Map.entry("线程池任务调度", List.of("线程池", "ThreadPoolExecutor", "Java 并发", "Java并发")),
            Map.entry("HTTP 请求语义", List.of("幂等", "HTTP")),
            Map.entry("TCP 连接建立", List.of("三次握手", "TCP")),
            Map.entry("输入边界", List.of("边界值", "输入边界", "接口测试", "软件测试")),
            Map.entry("可变默认参数", List.of("可变默认参数", "默认参数")),
            Map.entry("浅拷贝与嵌套对象", List.of("浅拷贝", "嵌套对象")),
            Map.entry("异步任务与阻塞调用", List.of("asyncio", "异步任务", "阻塞调用")),
            Map.entry("切片共享与追加", List.of("切片", "slice", "append")),
            Map.entry("map 查询与存在判断", List.of("comma-ok", "map 查询", "map查询")),
            Map.entry("channel 关闭与接收", List.of("channel", "通道关闭")),
            Map.entry("RAII 与作用域释放", List.of("RAII")),
            Map.entry("unique_ptr 所有权转移", List.of("unique_ptr", "所有权转移")),
            Map.entry("vector 扩容与引用失效", List.of("vector", "引用失效"))
    );
    private static final List<String> SKILLS = List.of("JavaScript", "TypeScript", "Vue", "React", "Node.js",
            "Kafka", "RabbitMQ", "RocketMQ", "消息队列", "Docker", "Kubernetes", "Linux", "Nginx", "Elasticsearch",
            "Python", "Go", "C++", "PostgreSQL", "MongoDB", "JVM", "MyBatis", "Spring Cloud", "微服务", "自动化测试",
            "单元测试", "性能测试", "测试用例", "HTML", "CSS", "浏览器", "Git", "算法", "数据结构");

    public Result match(Request request) {
        BankValidator.text(request.description(), 4000, "岗位描述");
        String text = request.description().strip();
        if (!List.of("BANK", "AI").contains(Objects.toString(request.questionMode(), "BANK")))
            throw ApiException.bad("请选择有效的出题方式");
        Pool pool = "AI".equals(request.questionMode()) ? dynamicPool(request) :
                planner.pool(request.direction(), request.difficulty(), List.of());
        List<Focus> options = pool.concepts();
        var matched = new LinkedHashMap<Focus, String>();
        var missing = new LinkedHashSet<String>();
        var proposals = new ArrayList<Suggestion>();
        if (!request.localOnly() && model.configured() && !options.isEmpty() && options.size() <= 200) {
            var catalog = new ArrayList<String>();
            for (var f : options)
                catalog.add((catalog.size() + 1) + ". " + pool.topics().get(f.topicId()) + " / " + f.concept());
            try {
                var extraction = model.request("岗位考点匹配", PROMPT, Map.of("description", text, "catalog", catalog),
                        Extraction.class, true);
                if (extraction != null && extraction.skills() != null) {
                    for (var skill : extraction.skills().stream().limit(20).toList()) {
                        if (skill == null || skill.quote() == null || skill.quote().isBlank() || skill.quote().length() > 40
                                || !text.contains(skill.quote()) || skill.number() < 0 || skill.number() > options.size()) continue;
                        if (!broadLanguage(skill.quote())) proposals.add(skill);
                    }
                }
            } catch (ApiException ignored) {
                // No JD or AI response is persisted. Local mapping remains usable during outages.
            }
        }

        // Specific matches win over broad terms such as "Spring" inside "Spring 事务".
        var words = new TreeMap<String, Focus>(Comparator.comparingInt(String::length).reversed()
                .thenComparing(String.CASE_INSENSITIVE_ORDER));
        for (var word : SKILLS) words.put(word, null);
        TERMS.values().forEach(names -> names.forEach(name -> words.put(name, null)));
        for (var f : options) {
            if (!broadLanguage(pool.topics().get(f.topicId()))) words.putIfAbsent(pool.topics().get(f.topicId()), f);
            for (var alias : TERMS.getOrDefault(f.concept(), List.of())) words.put(alias, f);
        }
        for (var f : options) words.put(f.concept(), f);
        var seen = new ArrayList<String>();
        for (var word : words.entrySet()) {
            String name = word.getKey();
            String quote = literal(text, name);
            if (quote == null || seen.stream().anyMatch(x -> contains(x, name))) continue;
            seen.add(quote);
            Focus choice = word.getValue();
            if (choice != null) matched.putIfAbsent(choice, quote);
            else if (options.stream().noneMatch(f -> contains(f.concept(), name)
                    || contains(pool.topics().get(f.topicId()), name))) missing.add(quote);
        }
        // Stable direct matches take precedence. A model may add paraphrases, but cannot
        // relabel an explicitly missing technology as an unrelated question in the pool.
        boolean ai = false;
        for (var skill : proposals) {
            String quote = skill.quote();
            var direct = matched.entrySet().stream().filter(e -> overlaps(e.getValue(), quote)).findFirst();
            if (direct.isPresent()) {
                if (skill.number() > 0 && direct.get().getKey().equals(options.get(skill.number() - 1))) ai = true;
                continue;
            }
            if (missing.stream().anyMatch(g -> overlaps(g, quote))) {
                if (skill.number() == 0) ai = true;
                continue;
            }
            if (skill.number() == 0) missing.add(quote);
            else matched.putIfAbsent(options.get(skill.number() - 1), quote);
            ai = true;
        }
        var matches = matched.entrySet().stream().sorted(Comparator.comparingInt(e -> text.indexOf(e.getValue())))
                .map(e -> new Match(e.getKey().topicId(), e.getKey().concept(), e.getValue())).toList();
        return new Result(matches, missing.stream().limit(20).toList(), ai);
    }

    private Pool dynamicPool(Request request) {
        BankValidator.text(request.direction(), 40, "求职方向");
        if (!List.of("综合", "基础", "进阶", "挑战").contains(Objects.toString(request.difficulty(), "")))
            throw ApiException.bad("面试难度无效");
        var track = dynamic.tracks().stream().filter(t -> t.direction().equals(request.direction())).findFirst()
                .orElseThrow(() -> ApiException.bad("请选择已有动态面试方向"));
        var topics = new LinkedHashMap<Long,String>();
        var questions = new ArrayList<cn.mockround.bank.Bank.Summary>();
        for (var f : track.focuses()) {
            topics.put(f.topicId(),f.topic());
            if ("综合".equals(request.difficulty()) || request.difficulty().equals(f.difficulty()))
                questions.add(new cn.mockround.bank.Bank.Summary(0,"",1,f.topicId(),f.concept(),f.difficulty(),"",""));
        }
        return new Pool(topics,questions);
    }

    private static boolean broadLanguage(String value) {
        return value != null && value.strip().matches("(?i)(Java|Python|Go|Golang|C\\+\\+)(\\s*后端|\\s*开发)?(实习生|工程师|开发)?");
    }

    private static boolean overlaps(String a, String b) { return contains(a, b) || contains(b, a); }

    private static boolean contains(String s, String word) { return literal(s, word) != null; }

    private static String literal(String text, String word) {
        var pattern = Pattern.compile("(?<![a-z0-9])" + Pattern.quote(word) + "(?![a-z0-9])", Pattern.CASE_INSENSITIVE);
        var m = pattern.matcher(text);
        return m.find() ? m.group() : null;
    }
}
