package cn.mockround.interview;

import cn.mockround.ai.ModelClient;
import cn.mockround.bank.Bank.*;
import cn.mockround.bank.BankService;
import cn.mockround.common.ApiException;
import cn.mockround.common.Json;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.ClassPathResource;

import java.nio.charset.StandardCharsets;
import java.util.*;

import static cn.mockround.interview.DynamicQuestions.*;
import static cn.mockround.interview.Interview.*;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class DynamicQuestionsTest {
    final BankService bank = mock(BankService.class);
    final ModelClient model = mock(ModelClient.class);
    final Json json = new Json(new ObjectMapper().findAndRegisterModules());
    final DynamicQuestions service = new DynamicQuestions(bank, model, json);
    final List<Guide> guides = json.list(new ClassPathResource("interview-guides.json")
            .getContentAsString(StandardCharsets.UTF_8), Guide.class);

    DynamicQuestionsTest() throws Exception {
        when(bank.topics()).thenReturn(List.of(new Topic(7, "计算机网络", "Java 后端,前端开发", "网络基础")));
        when(bank.catalog()).thenReturn(List.of());
    }

    private Start start(String... concepts) {
        return new Start("Python 开发", "综合", concepts.length, 1, "不应发送的项目经历", List.of(),
                Arrays.stream(concepts).map(c -> new InterviewPlanner.Focus(-101, c)).toList(), false, "AI", "熟悉 Python 可变默认参数");
    }

    private Guide guide(String concept) { return guides.stream().filter(g -> g.concept().equals(concept)).findFirst().orElseThrow(); }
    private Candidate candidate(int index, String concept) {
        var g = guide(concept);
        var items = new ArrayList<GeneratedItem>();
        for (int i = 0; i < g.points().size(); i++) {
            var point = g.points().get(i);
            items.add(new GeneratedItem(point.answer(), "结论及必要条件完整得1分，部分缺失得0.5分。", point.mistake(),
                    point.followUp(), point.clarify(), i + 1, point.answer()));
        }
        return new Candidate(index, "在预约服务中分析下面的场景。" + g.prompt(),
                String.join("\n", g.points().stream().map(Point::answer).toList()), g.hint(), items);
    }

    private void respond(Candidate... candidates) {
        when(model.configured()).thenReturn(true);
        when(model.request(anyString(), anyString(), any(), eq(Output.class), eq(false))).thenReturn(new Output(List.of(candidates)));
    }

    @Test
    void exposesOnlyFocusMetadataAndAlwaysChoosesLanguageBeforeSharedFundamentals() {
        network("ACTIVE", 2);
        var tracks = service.tracks();
        assertThat(tracks).extracting(Track::direction).contains("Python 开发", "Go 开发", "C++ 开发");
        var python = tracks.stream().filter(t -> t.direction().equals("Python 开发")).findFirst().orElseThrow();
        assertThat(python.focuses()).extracting(FocusOption::topic).contains("Python", "计算机网络");
        assertThat(json.write(tracks)).doesNotContain("私有题干", "参考答案", "默认参数表达式在函数定义时");
        var config = new Start("Python 开发", "基础", 1, 0, "", List.of(), null, false, "AI", "");
        for (int n = 0; n < 12; n++) assertThat(service.prepare(config).getFirst().snapshot().question().topicId()).isEqualTo(-101);
        verify(model, never()).request(anyString(), anyString(), any(), any(), anyBoolean());
    }

    @Test
    void freezesGeneratedRubricWithSourcesWithoutPersistingItInSharedBankOrSendingProject() {
        respond(candidate(0, "可变默认参数"));
        var slot = service.prepare(start("可变默认参数")).getFirst();
        assertThat(slot.questionId()).isZero();
        assertThat(slot.snapshot().origin()).isEqualTo("AI");
        assertThat(slot.snapshot().question().state()).isEqualTo("SESSION");
        assertThat(slot.snapshot().question().body().items()).allMatch(i -> i.max() == 1 && i.grading().contains("0.5"));
        assertThat(slot.snapshot().sources()).allMatch(s -> s.id() == 0 && s.url().startsWith("https://docs.python.org/3.12/"));
        assertThat(slot.snapshot().notice()).contains("未经独立审核", "本地自编");
        verify(model).request(eq("动态面试出题"), anyString(), argThat(data -> {
            String payload = json.write(data);
            return payload.contains("熟悉 Python 可变默认参数") && !payload.contains("不应发送的项目经历") && payload.contains("excerpt");
        }), eq(Output.class), eq(false));
        verify(bank, never()).save(anyLong(), any());
        verify(bank, never()).addMaterial(anyLong(), anyLong(), anyString(), anyString(), anyString(), anyString());
    }

    @Test
    void eachCandidateMustCiteTheEntireSuppliedExcerpt() {
        var valid = candidate(0, "可变默认参数");
        for (String quote : List.of("默认参数", "编造的技术结论，不在原始核对摘要中。")) {
            var items = new ArrayList<>(valid.items());
            var p = items.getFirst();
            items.set(0, new GeneratedItem(p.point(), p.grading(), p.mistake(), p.followUp(), p.clarify(), p.source(), quote));
            respond(new Candidate(0, valid.prompt(), valid.reference(), valid.hint(), items));
            var slot = service.prepare(start("可变默认参数")).getFirst();
            assertThat(slot.snapshot().origin()).isEqualTo("FALLBACK");
            assertThat(slot.snapshot().question().prompt()).isEqualTo(guide("可变默认参数").prompt());
        }
    }

    @Test
    void repeatedSourceIndexAndMissingPointCannotPassAsAnIndependentRubric() {
        var valid = candidate(0, "可变默认参数");
        respond(new Candidate(0, valid.prompt(), valid.reference(), valid.hint(), List.of(valid.items().getFirst(), valid.items().getFirst())));
        assertThat(service.prepare(start("可变默认参数")).getFirst().snapshot().origin()).isEqualTo("FALLBACK");
        respond(new Candidate(0, valid.prompt(), valid.reference(), valid.hint(), List.of(valid.items().getFirst())));
        assertThat(service.prepare(start("可变默认参数")).getFirst().snapshot().origin()).isEqualTo("FALLBACK");
    }

    @Test
    void missingOrDuplicateIndexFallsBackOnlyAffectedPlan() {
        var first = candidate(0, "可变默认参数");
        respond(first);
        var slots = service.prepare(start("可变默认参数", "浅拷贝与嵌套对象"));
        assertThat(slots).extracting(s -> s.snapshot().origin()).containsExactly("AI", "FALLBACK");
        respond(first, first);
        slots = service.prepare(start("可变默认参数", "浅拷贝与嵌套对象"));
        assertThat(slots).extracting(s -> s.snapshot().origin()).containsExactly("FALLBACK", "FALLBACK");
    }

    @Test
    void duplicatePromptsAndOutOfRangePlansAreRejected() {
        var first = candidate(0, "可变默认参数");
        var second = candidate(1, "浅拷贝与嵌套对象");
        respond(first, new Candidate(1, first.prompt(), second.reference(), second.hint(), second.items()));
        assertThat(service.prepare(start("可变默认参数", "浅拷贝与嵌套对象")))
                .allMatch(s -> s.snapshot().origin().equals("FALLBACK"));
        respond(new Candidate(12, first.prompt(), first.reference(), first.hint(), first.items()));
        assertThat(service.prepare(start("可变默认参数")).getFirst().snapshot().notice()).contains("不符合所选范围");
    }

    @Test
    void invalidSelectionFailsBeforeAnyModelRequest() {
        assertThatThrownBy(() -> service.prepare(start("不存在的考点"))).isInstanceOf(ApiException.class);
        assertThatThrownBy(() -> service.prepare(start("可变默认参数", "可变默认参数"))).isInstanceOf(ApiException.class);
        assertThatThrownBy(() -> service.prepare(new Start("Python 开发", "挑战", 1, 0, "", List.of(-101L), null, false, "AI", "")))
                .isInstanceOf(ApiException.class).hasMessageContaining("0 个可出题考点");
        assertThatThrownBy(() -> service.prepare(new Start("Python 开发", "基础", 1, 0, "", List.of(-102L), null, false, "AI", "")))
                .isInstanceOf(ApiException.class);
        assertThatThrownBy(() -> service.prepare(new Start("陌生方向", "基础", 1, 0, "", List.of(), null, false, "AI", "")))
                .isInstanceOf(ApiException.class);
        verifyNoInteractions(model);
    }

    @Test
    void providerFailureCreatesHonestFallbackWithoutLeakingItsMessage() {
        when(model.configured()).thenReturn(true);
        when(model.request(anyString(), anyString(), any(), eq(Output.class), eq(false)))
                .thenThrow(ApiException.bad("provider internal sensitive response"));
        var slots = service.prepare(start("可变默认参数", "浅拷贝与嵌套对象"));
        assertThat(slots).allMatch(s -> s.snapshot().origin().equals("FALLBACK"));
        assertThat(json.write(slots)).doesNotContain("provider internal sensitive response");
        assertThat(slots).extracting(s -> s.snapshot().question().family()).doesNotHaveDuplicates();
    }

    private void network(String state, int count) {
        var points = new ArrayList<Item>();
        for (int i = 0; i < count; i++) points.add(new Item("明确限定场景中的技术要点" + i, 1, "给分条件", "错误理解", "请说明请求的具体条件？",
                "这个判断的条件是否成立？", 12, "明确限定场景中的技术要点" + i));
        var body = new Body("参考回答", "提示", "自编", points, List.of());
        var q = new Question(1, "net", 1, 7, "HTTP 请求语义", "基础", "原理解释", "私有题干", body, "PUBLISHED", "", List.of(), null);
        when(bank.all()).thenReturn(List.of(q));
        when(bank.materials()).thenReturn(List.of(new Material(12, "m", 1, 7, "本地自编核对摘要", "https://example.com", "",
                String.join("\n", points.stream().map(Item::quote).toList()), state, null)));
    }

    @Test
    void withdrawnSourcesAndUnsupportedRubricSizesDoNotInflateCatalogOrReachModel() {
        for (String state : List.of("WITHDRAWN", "ARCHIVED")) {
            network(state, 2);
            assertThat(service.tracks()).flatExtracting(Track::focuses).noneMatch(f -> f.topicId() == 7);
            var config = new Start("Python 开发", "基础", 1, 0, "", List.of(7L), null, false, "AI", "");
            assertThatThrownBy(() -> service.prepare(config)).isInstanceOf(ApiException.class);
        }
        for (int count : List.of(1, 5)) {
            network("ACTIVE", count);
            assertThat(service.tracks()).flatExtracting(Track::focuses).noneMatch(f -> f.topicId() == 7);
        }
        verifyNoInteractions(model);
    }

    @Test
    void guideResourceProvidesNineBoundedSourceBackedFallbacks() {
        assertThat(guides).hasSize(9);
        assertThatCode(() -> validateGuides(guides)).doesNotThrowAnyException();
        assertThat(guides).extracting(Guide::key).doesNotHaveDuplicates();
        assertThat(guides).allSatisfy(g -> {
            assertThat(g.title()).contains("本地自编");
            assertThat(g.url()).startsWith("https://");
            assertThat(g.points()).hasSize(2);
        });
    }
}
