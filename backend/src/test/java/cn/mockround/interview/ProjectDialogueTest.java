package cn.mockround.interview;

import cn.mockround.ai.ModelClient;
import cn.mockround.common.ApiException;
import cn.mockround.common.Json;
import cn.mockround.interview.ProjectDialogue.*;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

import java.util.*;
import java.util.stream.Stream;
import static cn.mockround.interview.Interview.*;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class ProjectDialogueTest {
    final ModelClient model = mock(ModelClient.class);
    final ProjectDialogue dialogue = new ProjectDialogue(model);
    static final String OPENING = "请介绍你在二手平台项目中负责的工作？";
    static final String FIRST = "我们做了二手交易平台，用 Redis 优化了商品查询性能。";
    static final String PERSONAL = "这次性能优化中，你个人具体负责哪一部分？";
    static final String SECOND = "我主要负责商品详情的缓存设计。";
    static final String FAILURE = "如果卖家下架商品时缓存删除失败了，你会如何处理？";

    private State first() { return answer(new State(List.of(), OPENING, "", ""), FIRST); }

    private State answer(State state, String text) {
        var round = UUID.randomUUID();
        return state.answer(new Submit(round, "ANSWER", text, "TEXT"), round.toString());
    }

    private State next(State state, int limit) {
        return dialogue.next("Java 后端", "二手交易平台", limit, state, true);
    }

    private void decision(Decision result) {
        when(model.configured()).thenReturn(true);
        when(model.request(eq("项目追问"), anyString(), any(), eq(Decision.class), eq(true))).thenReturn(result);
    }

    @Test
    void personalContributionThenFailureCaseUseTheFullConfirmedConversation() {
        when(model.configured()).thenReturn(true);
        when(model.request(eq("项目追问"), anyString(), any(), eq(Decision.class), eq(true)))
                .thenAnswer(invocation -> {
                    Map<?,?> data = invocation.getArgument(2);
                    assertThat(data.keySet()).isEqualTo(Set.of("direction", "project", "turns", "remaining"));
                    assertThat(data.get("direction")).isEqualTo("Java 后端");
                    assertThat(data.get("project")).isEqualTo("二手交易平台");
                    assertThat(data.get("turns")).isEqualTo(List.of(Map.of("question", OPENING, "answer", FIRST)));
                    assertThat(data.get("remaining")).isEqualTo(2);
                    return new Decision("FOLLOW_UP", "Redis", PERSONAL);
                }).thenAnswer(invocation -> {
                    Map<?,?> data = invocation.getArgument(2);
                    assertThat(data.get("turns")).isEqualTo(List.of(
                            Map.of("question", OPENING, "answer", FIRST), Map.of("question", PERSONAL, "answer", SECOND)));
                    assertThat(data.get("remaining")).isEqualTo(1);
                    return new Decision("FOLLOW_UP", "商品详情的缓存设计", FAILURE);
                });

        var first = next(first(), 2);
        assertThat(first.prompt()).isEqualTo(PERSONAL);
        assertThat(first.outcome()).isEqualTo("FOLLOW_UP");
        assertThat(first.trigger()).isEqualTo("Redis");
        var second = next(answer(first, SECOND), 2);
        assertThat(second.prompt()).isEqualTo(FAILURE);
        assertThat(second.answers()).hasSize(2);
        assertThat(second.answers().getLast().trigger()).isEqualTo("Redis");
        var finished = next(answer(second, "事务提交后清理缓存，失败时记录任务并重试。"), 2);
        assertThat(finished.outcome()).isEqualTo("LIMIT");
        assertThat(finished.prompt()).isEmpty();
        assertThat(finished.answers()).hasSize(3);
        assertThat(finished.answers().getLast().trigger()).isEqualTo("商品详情的缓存设计");
        assertThat(finished.answers()).allMatch(a -> a.target() == null);
        verify(model, times(2)).request(anyString(), anyString(), any(), eq(Decision.class), eq(true));
    }

    @Test
    void zeroFollowUpsDoesNotContactTheModelAndOneStopsAfterTheFirstFollowUp() {
        assertThat(next(first(), 0).outcome()).isEqualTo("LIMIT");
        verifyNoInteractions(model);
        decision(new Decision("FOLLOW_UP", "Redis", PERSONAL));
        var follow = next(first(), 1);
        assertThat(next(answer(follow, SECOND), 1).outcome()).isEqualTo("LIMIT");
        verify(model, times(1)).request(anyString(), anyString(), any(), eq(Decision.class), eq(true));
    }

    @Test
    void sameOpeningCanLeadToDifferentFollowUpsWhenTheStudentAnswerChanges() {
        String measured = "我设计了缓存读取，P95 从 320 毫秒降到了 80 毫秒。";
        String measurement = "这两次压测的请求量和数据规模是怎样控制的？";
        when(model.configured()).thenReturn(true);
        when(model.request(eq("项目追问"), anyString(), any(), eq(Decision.class), eq(true)))
                .thenAnswer(invocation -> {
                    Map<?,?> data = invocation.getArgument(2);
                    List<?> turns = (List<?>) data.get("turns");
                    assertThat(turns).hasSize(1);
                    Map<?,?> turn = (Map<?,?>) turns.getFirst();
                    assertThat(turn.get("question")).isEqualTo(OPENING);
                    if (FIRST.equals(turn.get("answer"))) return new Decision("FOLLOW_UP", "Redis", PERSONAL);
                    assertThat(turn.get("answer")).isEqualTo(measured);
                    return new Decision("FOLLOW_UP", "P95 从 320 毫秒降到了 80 毫秒", measurement);
                });
        var team = next(first(), 2);
        var individual = next(answer(new State(List.of(), OPENING, "", ""), measured), 2);
        assertThat(team.prompt()).isEqualTo(PERSONAL);
        assertThat(individual.prompt()).isEqualTo(measurement);
        assertThat(individual.answers().getFirst().question()).isEqualTo(team.answers().getFirst().question());
        verify(model, times(2)).request(eq("项目追问"), anyString(), any(), eq(Decision.class), eq(true));
    }

    @Test
    void anExplicitNextEndsBeforeUsingAllAvailableFollowUps() {
        decision(new Decision("NEXT", "", ""));
        var result = next(first(), 2);
        assertThat(result.outcome()).isEqualTo("COMPLETE");
        assertThat(result.prompt()).isEmpty();
        assertThat(result.trigger()).isEmpty();
        assertThat(result.answers()).hasSize(1);
    }

    @Test
    void skippingAQuestionPreservesItsPromptAndDoesNotCallTheModel() {
        var round = UUID.randomUUID();
        var answered = new State(List.of(), PERSONAL, "Redis", "FOLLOW_UP")
                .answer(new Submit(round, "SKIP", null, "TEXT"), round.toString());
        assertThat(answered.answers()).containsExactly(new Answer(round.toString(), PERSONAL, "", "SKIP", null, "Redis", true));
        assertThat(next(answered, 2).outcome()).isEqualTo("SKIPPED");
        verifyNoInteractions(model);
    }

    @Test
    void recoveryAndMissingModelDoNotCreateTemplateQuestions() {
        var initial = first();
        var recovered = dialogue.next("Java 后端", "二手交易平台", 2, initial, false);
        assertThat(recovered.outcome()).isEqualTo("UNAVAILABLE");
        assertThat(recovered.prompt()).isBlank();
        assertThat(recovered.answers()).isEqualTo(initial.answers());
        verifyNoInteractions(model);
        assertThat(next(initial, 2).outcome()).isEqualTo("UNAVAILABLE");
        verify(model, never()).request(anyString(), anyString(), any(), any(), anyBoolean());
    }

    @Test
    void timeoutKeepsTheSubmittedWordsAndAllowsTheCallerToMoveOn() {
        when(model.configured()).thenReturn(true);
        when(model.request(anyString(), anyString(), any(), eq(Decision.class), eq(true)))
                .thenThrow(ApiException.bad("测试超时"));
        var initial = first();
        var result = next(initial, 2);
        assertThat(result.outcome()).isEqualTo("UNAVAILABLE");
        assertThat(result.answers()).isEqualTo(initial.answers());
        assertThat(result.prompt()).isEmpty();
    }

    static Stream<Decision> invalidOutputs() {
        return Stream.of(null,
                new Decision(null, "Redis", PERSONAL),
                new Decision("SCORE", "Redis", PERSONAL),
                new Decision("NEXT", "Redis", ""),
                new Decision("NEXT", "", PERSONAL),
                new Decision("FOLLOW_UP", null, PERSONAL),
                new Decision("FOLLOW_UP", "我", PERSONAL),
                new Decision("FOLLOW_UP", "。", PERSONAL),
                new Decision("FOLLOW_UP", "我负责数据库优化", PERSONAL),
                new Decision("FOLLOW_UP", "我们做了平台", PERSONAL),
                new Decision("FOLLOW_UP", "Redis", null),
                new Decision("FOLLOW_UP", "Redis", "你？"),
                new Decision("FOLLOW_UP", "Redis", "好，请介绍一下"),
                new Decision("FOLLOW_UP", "Redis", "你负责什么？如何验证？"),
                new Decision("FOLLOW_UP", "Redis", "你负责什么\n？"),
                new Decision("FOLLOW_UP", "Redis", "你负责什么\u2028？"),
                new Decision("FOLLOW_UP", "Redis", "你负责什么\u200b？"),
                new Decision("FOLLOW_UP", "Redis", "😀😀😀？"),
                new Decision("FOLLOW_UP", "Redis", "为什么".repeat(50) + "？"));
    }

    @ParameterizedTest
    @MethodSource("invalidOutputs")
    void invalidOutputNeverBecomesAnotherQuestion(Decision output) {
        decision(output);
        var initial = first();
        var result = next(initial, 2);
        assertThat(result.outcome()).isEqualTo("INVALID");
        assertThat(result.prompt()).isEmpty();
        assertThat(result.trigger()).isEmpty();
        assertThat(result.answers()).isEqualTo(initial.answers());
    }

    @Test
    void backgroundOrOlderAnswersCannotBeQuotedAsTheLatestAnswer() {
        var initial = first();
        var second = answer(new State(initial.answers(), PERSONAL, "Redis", "FOLLOW_UP"), SECOND);
        decision(new Decision("FOLLOW_UP", "Redis", FAILURE));
        assertThat(next(second, 2).outcome()).isEqualTo("INVALID");
        decision(new Decision("FOLLOW_UP", "二手交易平台", PERSONAL));
        assertThat(next(second, 2).outcome()).isEqualTo("INVALID");
    }

    @Test
    void overlyLongVerbatimQuoteIsNotAccepted() {
        var longAnswer = answer(new State(List.of(), OPENING, "", ""), "缓存".repeat(55));
        decision(new Decision("FOLLOW_UP", "缓存".repeat(51), PERSONAL));
        assertThat(next(longAnswer, 2).outcome()).isEqualTo("INVALID");
    }

    @Test
    void quotedLengthCountsCharactersRatherThanUtf16Surrogates() {
        String text = "我处理的是😀".repeat(14);
        assertThat(text.length()).isLessThan(100);
        assertThat(text.codePointCount(0, text.length())).isEqualTo(84);
        String quote = text + "𠮷".repeat(15);
        assertThat(quote.length()).isGreaterThan(100);
        assertThat(quote.codePointCount(0, quote.length())).isEqualTo(99);
        decision(new Decision("FOLLOW_UP", quote, "你具体怎样验证缓存方案的效果？"));
        var result = next(answer(new State(List.of(), OPENING, "", ""), quote), 2);
        assertThat(result.outcome()).isEqualTo("FOLLOW_UP");
        assertThat(result.trigger()).isEqualTo(quote);
    }

    @Test
    void repeatedQuestionIsRejectedAcrossSpacingPunctuationAndLatinCase() {
        var asked = "你如何验证 Redis 的缓存方案？";
        var current = answer(new State(List.of(), asked, "", ""), "我用 Redis 缓存商品详情");
        decision(new Decision("FOLLOW_UP", "Redis", " 你如何验证 ＲＥＤＩＳ的缓存方案? "));
        assertThat(next(current, 2).outcome()).isEqualTo("INVALID");
    }

    @Test
    void aQuestionAlreadyAskedBeforeTheLastTurnIsAlsoRejected() {
        var current = answer(new State(first().answers(), PERSONAL, "Redis", "FOLLOW_UP"), SECOND);
        decision(new Decision("FOLLOW_UP", "缓存设计", OPENING));
        assertThat(next(current, 2).outcome()).isEqualTo("INVALID");
    }

    @Test
    void invalidLimitAndMissingAnswersNeverIssueAModelRequest() {
        for (int limit : List.of(-1, 3)) {
            assertThatThrownBy(() -> next(first(), limit)).isInstanceOf(ApiException.class);
        }
        assertThat(next(new State(List.of(), OPENING, "", ""), 2).outcome()).isEqualTo("INVALID");
        verifyNoInteractions(model);
    }

    @Test
    void stateRoundTripsAndDoesNotAliasTheMutableInput() {
        var mutable = new ArrayList<Answer>();
        var state = new State(mutable, null, null, null);
        mutable.add(new Answer("outside", "question", "answer", "TEXT", null, "", false));
        assertThat(state.answers()).isEmpty();
        var json = new Json(new ObjectMapper());
        assertThat(json.read("{}", State.class)).isEqualTo(state);
        var confirmed = answer(new State(List.of(), OPENING, "", ""), FIRST);
        assertThat(json.read(json.write(confirmed), State.class)).isEqualTo(confirmed);
        assertThatThrownBy(() -> confirmed.answers().clear()).isInstanceOf(UnsupportedOperationException.class);
    }
}
