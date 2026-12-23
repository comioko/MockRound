package cn.mockround.interview;

import cn.mockround.ai.ModelClient;
import cn.mockround.ai.Evaluation.*;
import cn.mockround.auth.AccountMapper;
import cn.mockround.bank.BankService;
import cn.mockround.common.ApiException;
import cn.mockround.common.Json;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.annotation.Transactional;

import java.util.*;
import static cn.mockround.interview.DynamicQuestions.*;
import static cn.mockround.interview.Interview.*;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@SpringBootTest
@Transactional
@EnabledIfEnvironmentVariable(named = "MOCKROUND_IT", matches = "true")
class DynamicInterviewIntegrationTest {
    @Autowired InterviewService service;
    @Autowired InterviewStore store;
    @Autowired DynamicQuestions dynamic;
    @Autowired BankService bank;
    @Autowired AccountMapper accounts;
    @Autowired Json json;
    @MockitoBean ModelClient model;
    long user;
    final Start config = new Start("Python 开发","基础",1,1,"",List.of(),
            List.of(new InterviewPlanner.Focus(-101,"可变默认参数")),false,"AI","Python 可变默认参数岗位要求");

    @BeforeEach void init() { user = accounts.byUsername("admin").id; }

    Screen act(Screen s,String action,String text) {
        return service.submit(user,s.session().id(),new Submit(UUID.fromString(s.roundId()),action,text,"TEXT"));
    }

    Candidate candidate(Snapshot snapshot) {
        var q = snapshot.question();
        var points = new ArrayList<GeneratedItem>();
        for (int i = 0; i < q.body().items().size(); i++) {
            var p = q.body().items().get(i);
            points.add(new GeneratedItem(p.point(),p.grading(),p.mistake(),p.followUp(),p.clarify(),i+1,p.quote()));
        }
        return new Candidate(0,"在学生预约服务中，请分析这个条件明确的场景。"+q.prompt(),q.body().reference(),q.body().hint(),points);
    }

    void generated(Start start) {
        var c = candidate(dynamic.prepare(start).getFirst().snapshot());
        when(model.configured()).thenReturn(true);
        when(model.request(anyString(),anyString(),any(),eq(Output.class),eq(false))).thenReturn(new Output(List.of(c)));
    }

    Judgment full() {
        return new Judgment(List.of(new Decision(0,"已覆盖",1,"回答",0,"覆盖第一项",0,""),
                new Decision(1,"已覆盖",1,"回答",0,"覆盖第二项",0,"")),"已完成");
    }

    @Test void freezesRubricBeforeAnswerAndNeverPublishesOrLeaksItOnRefresh() {
        var before = bank.all();
        generated(config);
        var intro = service.start(user,config);
        long id = intro.session().id();
        var snapshot = store.get(user,id,false).current().snapshot();
        assertThat(snapshot.origin()).isEqualTo("AI");
        assertThat(intro.session().questionMode()).isEqualTo("AI");
        assertThat(json.write(intro)).doesNotContain("reference","sources","jobDescription",config.jobDescription());
        assertThatThrownBy(() -> service.report(user,id)).isInstanceOf(ApiException.class);
        assertThatThrownBy(() -> service.view(user+9999,id)).isInstanceOf(ApiException.class);
        var q = act(intro,"SKIP","");
        assertThat(q.prompt()).isEqualTo(snapshot.question().prompt());
        assertThat(q.feedback()).isNull();
        assertThat(q.hint()).isBlank();
        assertThat(service.view(user,id)).isEqualTo(q);
        when(model.request(anyString(),anyString(),any(),eq(Judgment.class),anyBoolean())).thenReturn(full());
        act(q,"ANSWER","回答");
        var report = service.report(user,id);
        var entry = report.entries().getFirst();
        assertThat(entry.questionOrigin()).isEqualTo("AI");
        assertThat(entry.generationNotice()).contains("未经独立审核");
        assertThat(entry.result().score()).isEqualTo(2);
        assertThat(entry.explanation().reference()).isEqualTo(snapshot.question().body().reference());
        assertThat(store.get(user,id,false).current().snapshot()).isEqualTo(snapshot);
        assertThat(bank.all()).isEqualTo(before);
        assertThatThrownBy(() -> service.report(user+9999,id)).isInstanceOf(ApiException.class);
        verify(model,times(1)).request(anyString(),anyString(),any(),eq(Output.class),anyBoolean());
        verify(model).request(eq("面试追问与评价"),anyString(),argThat(data -> {
            return data instanceof Map<?,?> value && Objects.equals(value.get("prompt"),snapshot.question().prompt())
                    && Objects.equals(value.get("reference"),snapshot.question().body().reference())
                    && Objects.equals(value.get("supplements"),List.of());
        }),eq(Judgment.class),eq(true));
    }

    @Test void unavailableGenerationAndEvaluationKeepHonestFallbackAndRetrySameFrozenQuestion() {
        var intro = service.start(user,config);
        long id = intro.session().id();
        var frozen = store.get(user,id,false).current().snapshot();
        assertThat(frozen.origin()).isEqualTo("FALLBACK");
        var q = act(intro,"SKIP","");
        var end = act(q,"ANSWER","回答"); // Null model result is pending; it cannot invent a preset follow-up.
        assertThat(end.session().stage()).isEqualTo("FINISHED");
        var entry = service.report(user,id).entries().getFirst();
        assertThat(entry.outcome()).isEqualTo("待评价");
        assertThat(entry.generationNotice()).contains("固定备用题");
        assertThat(entry.explanation().sources()).isNotEmpty();
        when(model.request(anyString(),anyString(),any(),eq(Judgment.class),anyBoolean())).thenReturn(full());
        assertThat(service.retry(user,id,0).entries().getFirst().result().score()).isEqualTo(2);
        assertThat(store.get(user,id,false).current().snapshot()).isEqualTo(frozen);
        verify(model,never()).request(anyString(),anyString(),any(),eq(Output.class),anyBoolean());
        assertThatThrownBy(() -> service.assign(user,id,0)).isInstanceOf(ApiException.class)
                .hasMessageContaining("暂时没有可用题目");
    }

    Start javaConfig() {
        var q = bank.catalog().getFirst();
        return new Start("Java 后端",q.difficulty(),1,0,"",List.of(),
                List.of(new InterviewPlanner.Focus(q.topicId(),q.concept())),false,"AI","");
    }

    @Test void sourceWithdrawalDuringGenerationPreventsSavingTheNewSession() {
        var start = javaConfig();
        var anchor = dynamic.prepare(start).getFirst().snapshot();
        var sessions = store.list(user);
        when(model.configured()).thenReturn(true);
        // Freeze the chosen template so the callback withdraws whichever source the request actually uses.
        when(model.request(anyString(),anyString(),any(),eq(Output.class),eq(false))).thenAnswer(call -> {
            for (var q : bank.catalog().stream().filter(q -> q.topicId()==anchor.question().topicId()
                    && q.concept().equals(anchor.question().concept())).toList())
                for (var source : bank.sources(bank.get(q.id()))) bank.withdraw(source.id());
            return new Output(List.of(candidate(anchor)));
        });
        assertThatThrownBy(() -> service.start(user,start)).isInstanceOf(ApiException.class)
                .hasMessageContaining("依据已撤回");
        assertThat(store.list(user)).isEqualTo(sessions);
    }

    @Test void withdrawalAfterStartBlocksNewGradingAndMarksExistingGradesUnverified() {
        var start = javaConfig();
        var intro = service.start(user,start);
        long id = intro.session().id();
        var frozen = store.get(user,id,false).current().snapshot();
        when(model.request(anyString(),anyString(),any(),eq(Judgment.class),anyBoolean())).thenReturn(full());
        act(act(intro,"SKIP",""),"ANSWER","回答");
        assertThat(service.report(user,id).entries().getFirst().result().score()).isEqualTo(2);
        bank.withdraw(frozen.sources().getFirst().id());
        var report = service.report(user,id);
        assertThat(report.entries().getFirst().result().items()).allMatch(m -> m.status().equals("待核查"));
        assertThat(report.entries().getFirst().explanation().sources()).allMatch(s -> s.withdrawn() && s.quote().isEmpty());
        assertThat(store.get(user,id,false).current().snapshot()).isEqualTo(frozen);
    }

    @Test void sourceWithdrawnBeforeAnswerLeavesItPendingAndPreventsProviderRetry() {
        var intro = service.start(user,javaConfig());
        long id = intro.session().id();
        var snapshot = store.get(user,id,false).current().snapshot();
        bank.withdraw(snapshot.sources().getFirst().id());
        act(act(intro,"SKIP",""),"ANSWER","回答");
        assertThat(service.report(user,id).entries().getFirst().outcome()).isEqualTo("待评价");
        assertThatThrownBy(() -> service.retry(user,id,0)).isInstanceOf(ApiException.class).hasMessageContaining("资料已撤回");
        assertThat(store.get(user,id,false).current().snapshot()).isEqualTo(snapshot);
        verify(model,never()).request(anyString(),anyString(),any(),eq(Judgment.class),anyBoolean());
    }

    @Test void oldPayloadAndStoredSlotsStayBankOnlyAndGuidedAiIsRejected() {
        var old = json.read("{\"direction\":\"Java 后端\",\"difficulty\":\"基础\",\"count\":1,\"followLimit\":0,\"project\":\"\",\"topicIds\":[1]}",Start.class);
        assertThat(old.dynamic()).isFalse();
        var intro = service.start(user,old);
        assertThat(intro.session().questionMode()).isEqualTo("BANK");
        assertThat(store.get(user,intro.session().id(),false).current().snapshot()).isNull();
        var oldSlot = json.read("{\"questionId\":1,\"topic\":\"Java 集合\",\"answers\":[],\"skipped\":false,\"done\":false,\"pending\":false}",Slot.class);
        assertThat(oldSlot.snapshot()).isNull();
        assertThat(oldSlot.rehearsals()).isEmpty();
        assertThatThrownBy(() -> service.start(user,new Start(config.direction(),config.difficulty(),1,1,"",List.of(),config.targets(),true,"AI","")))
                .isInstanceOf(ApiException.class);
        verify(model,never()).request(anyString(),anyString(),any(),eq(Output.class),anyBoolean());
        var coach = service.startCoach(user,new Coaching.Config("INTRO","Go 开发",false,0,""));
        assertThat(coach.session().direction()).isEqualTo("Go 开发");
    }

    @Test void initialRetryUsesOnlyFirstAnswerAndPreservesGeneratedRubric() {
        generated(config);
        var missing = new Judgment(List.of(new Decision(0,"已覆盖",1,"回答",0,"第一项",0,""),
                new Decision(1,"未提及",0,"",-1,"尚缺条件",0,"请说明另一个条件？")),"补充条件");
        when(model.request(anyString(),anyString(),any(),eq(Judgment.class),anyBoolean()))
                .thenThrow(ApiException.bad("临时不可用"));
        // Persist a two-turn completed session lacking initial grade, as after interrupted historical grading.
        var intro = service.start(user,config);
        long id = intro.session().id();
        var s = store.get(user,id,false);
        var snapshot = s.current().snapshot();
        var a = new Answer("a",snapshot.question().prompt(),"回答","TEXT",null,"",false);
        var b = new Answer("b","请说明另一个条件？","补答","TEXT",1,"回答",false);
        var grade = new Grade(List.of(new Line(0,"已覆盖",1,"回答",0,"覆盖",null,"",""),
                new Line(1,"已覆盖",1,"补答",1,"覆盖",null,"","")),"完成");
        var slot = s.current().add(a,false).add(b,false).assessed(grade,null);
        store.save(s,"FINISHED",0,List.of(slot),s.background());
        when(model.request(anyString(),anyString(),any(),eq(Judgment.class),eq(false))).thenReturn(missing);
        var report = service.retryInitial(user,id,0);
        assertThat(report.entries().getFirst().initial().score()).isEqualTo(1);
        assertThat(report.entries().getFirst().result().score()).isEqualTo(2);
        assertThat(store.get(user,id,false).current().snapshot()).isEqualTo(snapshot);
        verify(model).request(eq("答题评价"),anyString(),argThat(data -> {
            return data instanceof Map<?,?> value && Objects.equals(value.get("reference"),snapshot.question().body().reference())
                    && Objects.equals(value.get("turns"),List.of(new Turn(snapshot.question().prompt(),"回答")));
        }),eq(Judgment.class),eq(false));
    }
}
