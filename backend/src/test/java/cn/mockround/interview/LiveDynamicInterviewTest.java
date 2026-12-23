package cn.mockround.interview;

import cn.mockround.ai.ModelClient;
import cn.mockround.auth.AccountMapper;
import cn.mockround.bank.BankService;
import cn.mockround.common.ApiException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;

import java.util.*;
import static cn.mockround.interview.Interview.*;
import static org.assertj.core.api.Assertions.*;

/** Three optional provider requests: two-question and five-question generation, plus one synthetic evaluation. */
@SpringBootTest
@Transactional
@EnabledIfEnvironmentVariable(named = "MOCKROUND_LIVE_DYNAMIC", matches = "true")
class LiveDynamicInterviewTest {
    @Autowired DynamicQuestions dynamic;
    @Autowired InterviewService service;
    @Autowired InterviewStore store;
    @Autowired BankService bank;
    @Autowired AccountMapper accounts;
    @Autowired ModelClient model;

    @Test
    void defaultFiveQuestionGoSessionHasGeneratedLanguageAndSharedTopics() {
        assertThat(model.configured()).as("需要本地文本模型配置").isTrue();
        var before = bank.catalog();
        var slots = dynamic.prepare(new Start("Go 开发", "综合", 5, 0, "", List.of(), null, false, "AI", ""));
        assertThat(slots).hasSize(5).allSatisfy(s -> assertThat(s.snapshot().origin()).isEqualTo("AI"));
        assertThat(slots.getFirst().snapshot().question().topicId()).isEqualTo(-102);
        assertThat(slots).extracting(s -> s.snapshot().question().prompt()).doesNotHaveDuplicates();
        assertThat(bank.catalog()).isEqualTo(before);
        System.out.println("[LIVE DYNAMIC] 默认五题 Go 动态组卷完成，首题为 Go 专属考点，未写入公共题库。");
    }

    @Test
    void generatesFreezesAndEvaluatesOneSyntheticPythonAnswerWithoutPublishing() {
        assertThat(model.configured()).as("需要本地文本模型配置").isTrue();
        var before = bank.catalog();
        var track = dynamic.tracks().stream().filter(t -> t.direction().equals("Python 开发")).findFirst().orElseThrow();
        var targets = track.focuses().stream().filter(f -> f.topicId() < 0 && f.difficulty().equals("基础"))
                .map(f -> new InterviewPlanner.Focus(f.topicId(), f.concept())).distinct().limit(2).toList();
        assertThat(targets).hasSize(2);
        long user = accounts.byUsername("admin").id;
        var config = new Start("Python 开发", "基础", 2, 0, "", List.of(), targets, false,
                "AI", "虚构教学岗位：Python 开发实习生，需要理解函数参数与对象引用，能解释小型程序的行为。");
        var intro = service.start(user, config);
        long id = intro.session().id();
        var plan = store.get(user, id, false).plan();
        assertThat(plan).hasSize(2).allSatisfy(slot -> {
            assertThat(slot.snapshot()).isNotNull();
            assertThat(slot.snapshot().origin()).isEqualTo("AI");
            assertThat(slot.snapshot().question().id()).isZero();
            assertThat(slot.snapshot().sources()).isNotEmpty();
            assertThat(slot.snapshot().question().body().items()).hasSizeBetween(2, 4);
        });
        assertThat(plan).extracting(s -> s.snapshot().question().family()).doesNotHaveDuplicates();
        assertThat(service.view(user, id)).isEqualTo(intro);
        assertThat(intro.hint()).isBlank();
        assertThat(intro.feedback()).isNull();
        assertThatThrownBy(() -> service.report(user, id)).isInstanceOf(ApiException.class);
        var first = act(user, intro, "SKIP", "");
        assertThat(first.prompt()).isEqualTo(plan.getFirst().snapshot().question().prompt());
        assertThat(service.view(user, id)).isEqualTo(first);
        String synthetic = plan.getFirst().snapshot().question().body().reference();
        var second = act(user, first, "ANSWER", synthetic);
        assertThat(second.position()).isEqualTo(2);
        act(user, second, "SKIP", "");
        var report = service.report(user, id);
        var entry = report.entries().getFirst();
        assertThat(entry.result()).isNotNull();
        assertThat(entry.result().assessed()).isPositive();
        assertThat(entry.result().items()).allSatisfy(mark -> {
            if (!mark.evidence().isBlank()) assertThat(synthetic).contains(mark.evidence());
        });
        assertThat(store.get(user, id, false).plan()).extracting(Slot::snapshot)
                .containsExactlyElementsOf(plan.stream().map(Slot::snapshot).toList());
        assertThat(bank.catalog()).isEqualTo(before);
        System.out.println("[LIVE DYNAMIC] 两道 Python 题生成并冻结；一份合成回答完成评价；未发布到题库。此项仅验证联通与格式。");
    }

    private Screen act(long user, Screen screen, String action, String text) {
        return service.submit(user, screen.session().id(),
                new Submit(UUID.fromString(screen.roundId()), action, text, "TEXT"));
    }
}
