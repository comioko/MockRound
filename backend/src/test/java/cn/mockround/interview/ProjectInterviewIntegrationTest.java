package cn.mockround.interview;

import cn.mockround.ai.ModelClient;
import cn.mockround.ai.Evaluation.*;
import cn.mockround.auth.Account;
import cn.mockround.auth.AccountMapper;
import cn.mockround.common.ApiException;
import cn.mockround.interview.Interview.*;
import cn.mockround.interview.ProjectDialogue.Decision;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import java.util.*;
import java.util.concurrent.*;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/** Real transaction boundaries, isolated disposable student, and no provider calls. */
@SpringBootTest
@EnabledIfEnvironmentVariable(named = "MOCKROUND_IT", matches = "true")
class ProjectInterviewIntegrationTest {
    @Autowired InterviewService service;
    @Autowired InterviewStore store;
    @Autowired AccountMapper accounts;
    @Autowired JdbcClient db;
    @MockitoBean ModelClient model;
    long user;
    static final String FIRST = "我们开发了校园二手交易平台，使用 Redis 优化查询。";
    static final String SECOND = "我主要负责商品详情的缓存设计。";
    static final String THIRD = "提交事务后删除缓存，失败时记录任务重试。";
    static final String ONE = "这次性能优化中，你个人具体负责了哪一部分？";
    static final String TWO = "如果卖家下架商品时缓存删除失败了，你会如何处理？";

    @BeforeEach
    void prepare() {
        var account = new Account();
        account.username = "proj_" + UUID.randomUUID().toString().replace("-", "").substring(0, 18);
        account.displayName = "项目追问测试";
        account.passwordHash = "not-a-login-password";
        account.role = "STUDENT";
        account.enabled = true;
        accounts.insert(account);
        user = account.id;
    }

    @AfterEach
    void cleanup() {
        db.sql("DELETE FROM interview WHERE user_id=?").param(user).update();
        db.sql("DELETE FROM project_profile WHERE user_id=?").param(user).update();
        accounts.deleteById(user);
    }

    Screen start(int limit) {
        return service.start(user,new Start("Java 后端","基础",1,limit,"校园二手交易平台",List.of(1L)));
    }
    Screen act(Screen screen, String action, String text) {
        return service.submit(user,screen.session().id(),input(screen,action,text));
    }
    Submit input(Screen screen, String action, String text) {
        return new Submit(UUID.fromString(screen.roundId()),action,text,"TEXT");
    }
    void follow() {
        when(model.configured()).thenReturn(true);
        when(model.request(eq("项目追问"),anyString(),any(),eq(Decision.class),eq(true)))
                .thenReturn(new Decision("FOLLOW_UP","Redis",ONE),new Decision("FOLLOW_UP","商品详情的缓存设计",TWO));
    }

    @Test
    void fullProjectConversationIsDurableIdempotentAndSeparateFromTechnicalGrades() {
        var intro = start(2);
        long id = intro.session().id();
        var project = act(intro,"ANSWER","我是一名计算机专业学生。");
        assertThat(project.session().stage()).isEqualTo("PROJECT");
        assertThat(project.followNumber()).isZero();
        follow();
        var first = act(project,"ANSWER",FIRST);
        assertThat(first.session().stage()).isEqualTo("PROJECT");
        assertThat(first.topic()).isEqualTo("项目经历");
        assertThat(first.followNumber()).isEqualTo(1);
        assertThat(first.prompt()).isEqualTo(ONE);
        assertThat(first.hint()).isBlank();
        assertThat(first.feedback()).isNull();
        assertThat(first.session().answered()).isZero();
        assertThat(first.session().followUps()).isZero();
        assertThat(service.view(user,id)).isEqualTo(first);
        assertThat(act(project,"ANSWER","重复提交不应覆盖")).isEqualTo(first);
        assertThatThrownBy(() -> service.view(user+999999,id)).isInstanceOf(ApiException.class);
        assertThatThrownBy(() -> service.report(user,id)).isInstanceOf(ApiException.class);
        var second = act(first,"ANSWER",SECOND);
        assertThat(second.followNumber()).isEqualTo(2);
        assertThat(second.prompt()).isEqualTo(TWO);
        assertThat(second.session().followUps()).isEqualTo(1);
        assertThat(second.transcript()).extracting(Answer::text).containsExactly("我是一名计算机专业学生。",FIRST,SECOND);
        var question = act(second,"ANSWER",THIRD);
        assertThat(question.session().stage()).isEqualTo("QUESTION");
        assertThat(question.followNumber()).isZero();
        assertThat(question.session().followUps()).isEqualTo(2);
        assertThat(question.session().answered()).isZero();
        assertThat(act(second,"ANSWER",THIRD)).isEqualTo(question);
        verify(model,times(2)).request(anyString(),anyString(),any(),eq(Decision.class),anyBoolean());
        verify(model,never()).request(anyString(),anyString(),any(),eq(Judgment.class),anyBoolean());
        when(model.request(anyString(),anyString(),any(),eq(Judgment.class),anyBoolean()))
                .thenReturn(new Judgment(List.of(new cn.mockround.ai.Evaluation.Decision(
                        0,"已覆盖",1,"技术回答",0,"已覆盖本题第一项",0,"")),"继续练习"));
        var end = act(question,"ANSWER","技术回答");
        assertThat(end.session().stage()).isEqualTo("FINISHED");
        var report = service.report(user,id);
        assertThat(report.background().projectDialogue().outcome()).isEqualTo("LIMIT");
        assertThat(report.background().projectAnswer().text()).isEqualTo(FIRST);
        var answers = report.background().projectDialogue().answers();
        assertThat(answers).extracting(Answer::text).containsExactly(FIRST,SECOND,THIRD);
        assertThat(answers).extracting(Answer::trigger).containsExactly("","Redis","商品详情的缓存设计");
        assertThat(answers).allMatch(a -> a.target()==null);
        assertThat(report.entries()).hasSize(1);
        assertThat(report.entries().getFirst().answers()).extracting(Answer::text).containsExactly("技术回答");
        assertThat(report.topics()).hasSize(1);
        assertThat(report.topics().getFirst().score()).isEqualTo(1);
        assertThat(report.topics().getFirst().max()).isEqualTo(1);
        assertThat(service.history(user)).containsExactly(report.session());
        service.removeProfile(user,true);
        var cleared = service.report(user,id);
        assertThat(cleared.background().projectDialogue()).isNull();
        assertThat(cleared.background().projectAnswer()).isNull();
        assertThat(cleared.background().project()).isEmpty();
        assertThat(cleared.session().followUps()).isZero();
        assertThat(cleared.entries()).isEqualTo(report.entries());
        assertThat(cleared.topics()).isEqualTo(report.topics());
    }

    @ParameterizedTest
    @ValueSource(ints = {0,1,2})
    void configuredLimitStopsAtExactlyTheRequestedNumberOfFollowUps(int limit) {
        var current = act(start(limit),"SKIP","");
        follow();
        for (int n=0;n<=limit;n++) {
            current = act(current,"ANSWER",List.of(FIRST,SECOND,THIRD).get(n));
            assertThat(current.session().stage()).isEqualTo(n<limit ? "PROJECT" : "QUESTION");
        }
        assertThat(current.session().followUps()).isEqualTo(limit);
        assertThat(store.get(user,current.session().id(),false).background().projectDialogue().answers()).hasSize(limit+1);
        verify(model,times(limit)).request(eq("项目追问"),anyString(),any(),eq(Decision.class),eq(true));
    }

    @Test
    void skippingEitherProjectOpeningOrFollowUpImmediatelyMovesToTheTechnicalQuestion() {
        var opening = act(start(2),"SKIP","");
        assertThat(act(opening,"SKIP","").session().stage()).isEqualTo("QUESTION");
        verifyNoInteractionsAfterOpening();
        var other = act(start(2),"SKIP","");
        follow();
        var followUp = act(other,"ANSWER",FIRST);
        var next = act(followUp,"SKIP","");
        assertThat(next.session().stage()).isEqualTo("QUESTION");
        var state = store.get(user,next.session().id(),false).background().projectDialogue();
        assertThat(state.outcome()).isEqualTo("SKIPPED");
        assertThat(state.answers().getLast().question()).isEqualTo(ONE);
        assertThat(state.answers().getLast().skipped()).isTrue();
        verify(model,times(1)).request(eq("项目追问"),anyString(),any(),eq(Decision.class),eq(true));
    }

    private void verifyNoInteractionsAfterOpening() {
        verify(model,never()).request(anyString(),anyString(),any(),any(),anyBoolean());
    }

    @ParameterizedTest
    @ValueSource(strings = {"unconfigured","next","invalid","timeout"})
    void unavailableOrUnneededFollowUpsKeepTheAnswerAndMoveOn(String scenario) {
        var project = act(start(2),"SKIP","");
        if (!scenario.equals("unconfigured")) {
            when(model.configured()).thenReturn(true);
            var stub = when(model.request(eq("项目追问"),anyString(),any(),eq(Decision.class),eq(true)));
            if (scenario.equals("timeout")) stub.thenThrow(ApiException.bad("模拟服务超时"));
            else stub.thenReturn(scenario.equals("next") ? new Decision("NEXT","","") :
                    new Decision("FOLLOW_UP","学生没有说过的话",ONE));
        }
        var next = act(project,"ANSWER",FIRST);
        assertThat(next.session().stage()).isEqualTo("QUESTION");
        var state = store.get(user,next.session().id(),false).background().projectDialogue();
        assertThat(state.answers()).extracting(Answer::text).containsExactly(FIRST);
        assertThat(state.prompt()).isBlank();
        assertThat(state.outcome()).isEqualTo(switch(scenario) {
            case "next" -> "COMPLETE";
            case "invalid" -> "INVALID";
            default -> "UNAVAILABLE";
        });
        assertThat(act(next,"END","").session().stage()).isEqualTo("FINISHED");
        assertThat(service.report(user,next.session().id()).entries().getFirst().outcome()).isEqualTo("未考查");
    }

    @Test
    void guidedProjectUsesTheSameDialogueAndAnEarlyEndKeepsConfirmedAnswers() {
        var project = service.start(user,new Start("Java 后端","基础",1,2,"校园二手平台",List.of(1L),null,true));
        assertThat(project.session().stage()).isEqualTo("PROJECT");
        follow();
        var first = act(project,"ANSWER",FIRST);
        assertThat(first.session().guided()).isTrue();
        assertThat(first.hint()).isBlank();
        act(first,"END","");
        var report = service.report(user,first.session().id());
        assertThat(report.background().projectDialogue().answers()).extracting(Answer::text).containsExactly(FIRST);
        assertThat(report.entries().getFirst().outcome()).isEqualTo("未考查");
        assertThat(report.session().followUps()).isZero();
    }

    @Test
    void legacyProjectCanResumeAndLegacyFinishedReportKeepsItsSingleAnswer() {
        var project = act(start(0),"SKIP","");
        long id = project.session().id();
        db.sql("UPDATE interview SET background=JSON_REMOVE(background,'$.projectDialogue') WHERE id=?").param(id).update();
        var oldOpening = service.view(user,id);
        assertThat(oldOpening.prompt()).isEqualTo(project.prompt());
        assertThat(oldOpening.followNumber()).isZero();
        var tech = act(oldOpening,"ANSWER",FIRST);
        act(tech,"END","");
        db.sql("UPDATE interview SET background=JSON_REMOVE(background,'$.projectDialogue','$.coaching') WHERE id=?").param(id).update();
        var old = service.report(user,id);
        assertThat(old.background().projectDialogue()).isNull();
        assertThat(old.background().projectAnswer().text()).isEqualTo(FIRST);
        assertThat(service.view(user,id).transcript().stream().filter(a -> a.text().equals(FIRST))).hasSize(1);
    }

    @ParameterizedTest
    @ValueSource(booleans = {false,true})
    void recoveringOrClearingAStalledCallPreventsLateModelOutputFromChangingProgress(boolean clear) throws Exception {
        var project = act(start(2),"SKIP","");
        long id = project.session().id();
        var entered = new CountDownLatch(1);
        var release = new CountDownLatch(1);
        when(model.configured()).thenReturn(true);
        when(model.request(eq("项目追问"),anyString(),any(),eq(Decision.class),eq(true))).thenAnswer(call -> {
            entered.countDown();
            assertThat(release.await(15,TimeUnit.SECONDS)).isTrue();
            return new Decision("FOLLOW_UP","Redis",ONE);
        });
        try (var pool = Executors.newSingleThreadExecutor()) {
            var pending = pool.submit(() -> act(project,"ANSWER",FIRST));
            try {
                assertThat(entered.await(8,TimeUnit.SECONDS)).isTrue();
                var thinking = service.view(user,id);
                assertThat(thinking.session().stage()).isEqualTo("GRADING");
                assertThat(thinking.recoverable()).isFalse();
                assertThat(thinking.transcript().getLast().text()).isEqualTo(FIRST);
                assertThat(act(project,"ANSWER",FIRST)).isEqualTo(thinking);
                assertThat(act(thinking,"RECOVER","")).isEqualTo(thinking);
                assertThatThrownBy(() -> service.removeProfile(user,true)).isInstanceOf(ApiException.class);
                db.sql("UPDATE interview SET updated_at=DATE_SUB(CURRENT_TIMESTAMP,INTERVAL 31 SECOND) WHERE id=?")
                        .param(id).update();
                var timedOut = service.view(user,id);
                assertThat(timedOut.recoverable()).isTrue();
                if (clear) service.removeProfile(user,true);
                else act(timedOut,"RECOVER","");
                var next = service.view(user,id);
                assertThat(next.session().stage()).isEqualTo("QUESTION");
                assertThat(next.followNumber()).isZero();
                release.countDown();
                assertThat(pending.get(8,TimeUnit.SECONDS)).isEqualTo(next);
                assertThat(service.view(user,id)).isEqualTo(next);
                var background = store.get(user,id,false).background();
                if (clear) {
                    assertThat(background.projectDialogue()).isNull();
                    assertThat(background.projectAnswer()).isNull();
                    assertThat(next.transcript()).noneMatch(a -> a.text().equals(FIRST));
                } else {
                    assertThat(background.projectDialogue().outcome()).isEqualTo("RECOVERED");
                    assertThat(background.projectDialogue().answers()).extracting(Answer::text).containsExactly(FIRST);
                }
                verify(model,times(1)).request(eq("项目追问"),anyString(),any(),eq(Decision.class),eq(true));
                verify(model,never()).request(anyString(),anyString(),any(),eq(Judgment.class),anyBoolean());
            } finally {
                release.countDown();
            }
        }
    }
}
