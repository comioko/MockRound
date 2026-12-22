package cn.mockround;

import cn.mockround.ai.*;
import cn.mockround.ai.Evaluation.*;
import cn.mockround.auth.AccountMapper;
import cn.mockround.bank.BankService;
import cn.mockround.common.ApiException;
import cn.mockround.interview.*;
import cn.mockround.interview.Interview.*;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.annotation.Transactional;

import java.util.*;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@SpringBootTest
@Transactional
@EnabledIfEnvironmentVariable(named = "MOCKROUND_IT", matches = "true")
class InterviewIntegrationTest {
    @Autowired InterviewService interviews;
    @Autowired org.springframework.jdbc.core.simple.JdbcClient db;
    @Autowired AccountMapper accounts;
    @Autowired BankService bank;
    @MockitoBean ModelClient model;
    private long user;
    private final Start basic = new Start("Java 后端","基础",1,1,"",List.of(1L));

    @BeforeEach
    void setup() { user = accounts.byUsername("admin").id; }

    private Submit respond(Screen state,String answer) {
        return new Submit(UUID.fromString(state.roundId()),"ANSWER",answer,"TEXT");
    }

    private Screen action(Screen state,String action) {
        return interviews.submit(user,state.session().id(),new Submit(UUID.fromString(state.roundId()),action,"","TEXT"));
    }

    @Test
    void confirmedConceptsAreValidatedAndKeptInOrder() {
        var matcher = new InterviewPlanner.Focus(2L, "联合索引");
        var transaction = new InterviewPlanner.Focus(5L, "声明式事务");
        var config = new Start("Java 后端", "综合", 2, 0, "", List.of(), List.of(matcher, transaction));
        var screen = interviews.start(user, config);
        assertThat(screen.session().tailored()).isTrue();
        action(screen, "END");
        assertThat(interviews.report(user,screen.session().id()).entries()).extracting(e -> e.question().concept())
                .containsExactly("联合索引", "声明式事务");
        assertThatThrownBy(() -> interviews.start(user,
                new Start("前端开发","综合",1,1,"",List.of(),List.of(matcher)))).isInstanceOf(ApiException.class);
        assertThatThrownBy(() -> interviews.start(user,
                new Start("Java 后端","综合",2,1,"",List.of(),List.of(matcher,matcher)))).isInstanceOf(ApiException.class);
        assertThatThrownBy(() -> interviews.start(user,
                new Start("Java 后端","综合",1,1,"",List.of(),List.of()))).isInstanceOf(ApiException.class);
    }

    @Test
    void retryRefreshAndConsolidateFollowUp() {
        var missing = new Decision(1,"未提及",0,"",-1,"尚未涉及",0,"还需要什么条件？");
        var full = new Decision(0,"已覆盖",1,"第一点",0,"原因",0,"");
        var supplement = new Decision(1,"已覆盖",1,"第二点",1,"补答覆盖",0,"");
        when(model.request(anyString(),anyString(),any(),eq(Judgment.class),anyBoolean()))
                .thenReturn(new Judgment(List.of(full,missing),"请补充"),new Judgment(List.of(full,supplement),"回答完整"));
        var started = interviews.start(user,basic);
        long id = started.session().id();
        assertThatThrownBy(() -> interviews.report(user,id)).isInstanceOf(ApiException.class);
        assertThatThrownBy(() -> interviews.view(user+9999,id)).isInstanceOf(ApiException.class);
        var q = action(started,"SKIP");
        assertThat(q.hint()).isEmpty();
        assertThatThrownBy(() -> action(q,"REPEAT")).isInstanceOf(ApiException.class);
        var request = respond(q,"第一点");
        var follow = interviews.submit(user,id,request);
        assertThat(follow.feedback()).isNull();
        assertThat(follow.followNumber()).isEqualTo(1);
        assertThat(interviews.submit(user,id,request)).isEqualTo(follow);
        assertThat(interviews.view(user,id)).isEqualTo(follow);
        var finish = interviews.submit(user,id,respond(follow,"第一点和第二点"));
        assertThat(finish.session().stage()).isEqualTo("FINISHED");
        var report = interviews.report(user,id);
        assertThat(report.topics().getFirst().score()).isEqualTo(2);
        assertThat(report.topics().getFirst().max()).isEqualTo(2);
        assertThat(report.entries().getFirst().result().items().getLast().turn()).isEqualTo(1);
        assertThat(report.entries().getFirst().initial().score()).isEqualTo(1);
        var task = interviews.assign(user,id,0);
        assertThat(task.family()).isNotEqualTo(report.entries().getFirst().question().family());
        assertThatThrownBy(() -> interviews.report(user+9999,id)).isInstanceOf(ApiException.class);
    }

    @Test
    void guidedFeedbackCanBeRestoredAndReplayedWithoutAddingScores() {
        var config = new Start("Java 后端","基础",1,0,"",List.of(1L),null,true);
        var q = interviews.start(user,config);
        long id = q.session().id();
        assertThat(q.session().stage()).isEqualTo("QUESTION");
        assertThat(q.hint()).isNotBlank();
        assertThat(q.feedback()).isNull();
        var decision = new Decision(0,"已覆盖",1,"第一点",0,"原因",0,"");
        when(model.request(anyString(),anyString(),any(),eq(Judgment.class),anyBoolean()))
                .thenReturn(new Judgment(List.of(decision),"补充第二点"));
        var result = interviews.submit(user,id,new Submit(UUID.fromString(q.roundId()),"ANSWER","第一点","TEXT",true));
        assertThat(result.session().stage()).isEqualTo("FEEDBACK");
        assertThat(result.feedback().usedHint()).isTrue();
        assertThat(result.feedback().explanation().reference()).isNotBlank();
        assertThat(interviews.view(user,id)).isEqualTo(result);
        assertThatThrownBy(() -> interviews.report(user,id)).isInstanceOf(ApiException.class);
        var repeat = action(result,"REPEAT");
        assertThat(repeat.prompt()).isEqualTo(q.prompt());
        assertThat(repeat.feedback()).isNull();
        assertThat(action(result,"NEXT")).isEqualTo(repeat);
        var again = interviews.submit(user,id,respond(repeat,"第一点和第二点"));
        assertThat(again.feedback().previous()).hasSize(1);
        assertThat(again.feedback().usedHint()).isFalse();
        assertThat(action(again,"NEXT").session().stage()).isEqualTo("FINISHED");
        var report = interviews.report(user,id);
        assertThat(report.entries()).hasSize(1);
        assertThat(report.entries().getFirst().previous().getFirst().usedHint()).isTrue();
        assertThat(report.topics().getFirst().score()).isEqualTo(1);
    }

    @Test
    void endingOrSkippingAnUnsubmittedRetryKeepsTheLastConfirmedGrade() {
        var config = new Start("Java 后端","基础",1,0,"",List.of(1L),null,true);
        var mark = new Decision(0,"已覆盖",1,"第一点",0,"原因",0,"");
        when(model.request(anyString(),anyString(),any(),eq(Judgment.class),anyBoolean()))
                .thenReturn(new Judgment(List.of(mark),"补充第二点"));
        for (String exit : List.of("END", "SKIP")) {
            var q = interviews.start(user,config);
            long id = q.session().id();
            var first = interviews.submit(user,id,respond(q,"第一点"));
            var retry = action(first,"REPEAT");
            assertThat(retry.awaitingRepeat()).isTrue();
            assertThat(retry.session().answered()).isEqualTo(1);
            action(retry,exit);
            var report = interviews.report(user,id);
            assertThat(report.entries().getFirst()).isEqualTo(first.feedback());
            assertThat(report.topics().getFirst().score()).isEqualTo(1);
        }
    }

    @Test
    void sessionsWithoutTheNewJsonFieldsCanStillBeResumedAndReviewed() {
        var start = interviews.start(user,basic);
        long id = start.session().id();
        db.sql("""
                UPDATE interview SET
                    plan=JSON_REMOVE(plan,'$[0].retrospective','$[0].firstGrade','$[0].rehearsals','$[0].usedHint'),
                    background=JSON_REMOVE(background,'$.coaching')
                WHERE id=?
                """).param(id).update();
        var legacy = interviews.view(user,id);
        assertThat(legacy.session().kind()).isEqualTo("TECH");
        assertThat(legacy.session().guided()).isFalse();
        assertThat(legacy.session().tailored()).isFalse();
        var question = action(legacy,"SKIP");
        action(question,"SKIP");
        assertThat(interviews.report(user,id).entries().getFirst().previous()).isEmpty();
    }

    @Test
    void skipEndAndClearProject() {
        var config = new Start("Java 后端","综合",3,0,"我的课表小程序",List.of());
        var intro = interviews.start(user,config);
        var project = action(intro,"SKIP");
        assertThat(project.session().stage()).isEqualTo("PROJECT");
        var first = action(project,"SKIP");
        var second = action(first,"SKIP");
        var end = action(second,"END");
        interviews.removeProfile(user,true);
        var report = interviews.report(user,end.session().id());
        assertThat(report.background().project()).isBlank();
        assertThat(report.entries()).extracting(Entry::outcome).containsExactly("已跳过","未考查","未考查");
        assertThat(report.topics()).allMatch(t -> t.max()==0);
    }

    @Test
    void aTimedOutInitialGradeCanBeRecoveredWithoutShowingTheSupplementOrReplacingTheTotal() {
        var first = new Decision(0,"已覆盖",1,"第一点",0,"原因",0,"");
        var later = new Decision(1,"已覆盖",1,"补充内容",1,"补充后覆盖",0,"");
        var missing = new Decision(1,"未提及",0,"",-1,"没有说明",0,"");
        when(model.request(anyString(),anyString(),any(),eq(Judgment.class),anyBoolean()))
                .thenThrow(ApiException.bad("初答超时"))
                .thenReturn(new Judgment(List.of(first,later),"最终建议"))
                .thenAnswer(invocation -> {
                    Map<?,?> payload = invocation.getArgument(2);
                    assertThat(payload.get("turns")).isEqualTo(List.of(new Turn(payload.get("prompt").toString(),"第一点")));
                    return new Judgment(List.of(first,missing),"初答建议");
                });
        var question = action(interviews.start(user,basic),"SKIP");
        long id = question.session().id();
        var follow = interviews.submit(user,id,respond(question,"第一点"));
        assertThatThrownBy(() -> interviews.retryInitial(user,id,0)).isInstanceOf(ApiException.class);
        interviews.submit(user,id,respond(follow,"补充内容"));
        var before = interviews.report(user,id);
        assertThat(before.entries().getFirst().initial()).isNull();
        assertThatThrownBy(() -> interviews.retryInitial(user+9999,id,0)).isInstanceOf(ApiException.class);
        var recovered = interviews.retryInitial(user,id,0);
        assertThat(recovered.topics()).isEqualTo(before.topics());
        var entry = recovered.entries().getFirst();
        assertThat(entry.result()).isEqualTo(before.entries().getFirst().result());
        assertThat(entry.initial().score()).isEqualTo(1);
        assertThat(entry.initialRetried()).isTrue();
        assertThat(interviews.retryInitial(user,id,0)).isEqualTo(recovered);
        verify(model,times(3)).request(anyString(),anyString(),any(),eq(Judgment.class),anyBoolean());
    }

    @Test
    void timeoutSavesTranscriptAndPermitsLaterGrading() {
        var config = new Start("Java 后端","基础",1,0,"",List.of(1L));
        when(model.request(anyString(),anyString(),any(),eq(Judgment.class),anyBoolean()))
                .thenThrow(ApiException.bad("模拟超时"))
                .thenReturn(new Judgment(List.of(new Decision(0,"已覆盖",1,"回答",0,"理由",0,"")),""));
        var q = action(interviews.start(user,config),"SKIP");
        long id = q.session().id();
        interviews.submit(user,id,respond(q,"我的回答"));
        var result = interviews.report(user,id).entries().getFirst();
        assertThat(result.outcome()).isEqualTo("待评价");
        assertThat(result.answers().getFirst().text()).isEqualTo("我的回答");
        assertThat(interviews.retry(user,id,0).topics().getFirst().score()).isEqualTo(1);
        assertThatThrownBy(() -> interviews.start(user,new Start("Java 后端","挑战",10,0,"",List.of(1L))))
                .isInstanceOf(ApiException.class);
    }
}
