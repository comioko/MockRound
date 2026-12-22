package cn.mockround.interview;

import cn.mockround.ai.ModelClient;
import cn.mockround.auth.AccountMapper;
import cn.mockround.common.ApiException;
import cn.mockround.interview.Coaching.*;
import cn.mockround.interview.Interview.*;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@SpringBootTest
@Transactional
@EnabledIfEnvironmentVariable(named = "MOCKROUND_IT", matches = "true")
class CoachingIntegrationTest {
    @Autowired InterviewService service;
    @Autowired AccountMapper accounts;
    @MockitoBean ModelClient model;
    long user;

    @BeforeEach
    void prepare() { user = accounts.byUsername("admin").id; }

    Screen act(Screen screen, String action, String answer) {
        return service.submit(user,screen.session().id(),
                new Submit(UUID.fromString(screen.roundId()),action,answer,"TEXT"));
    }

    @Test
    void followsStudentWordsAndKeepsFeedbackOutsideTechnicalGrades() {
        when(model.configured()).thenReturn(true);
        when(model.request(anyString(),anyString(),any(),eq(Probe.class),eq(true)))
                .thenReturn(new Probe("商品缓存","商品下架后，如何处理旧缓存？"));
        when(model.request(anyString(),anyString(),any(),eq(Comment.class),eq(true)))
                .thenReturn(new Comment("删除缓存","能讲清失效步骤","验证依据不足","给出测试场景"));
        var start = service.startCoach(user,new Config("PROJECT","Java 后端",true,1,"二手平台"));
        long id = start.session().id();
        assertThat(start.hint()).isNotBlank();
        var follow = act(start,"ANSWER","我负责商品缓存");
        assertThat(follow.prompt()).contains("下架");
        assertThat(follow.preset()).isFalse();
        assertThat(act(start,"ANSWER","重复")).isEqualTo(follow);
        assertThat(service.view(user,id)).isEqualTo(follow);
        assertThatThrownBy(() -> service.report(user,id)).isInstanceOf(ApiException.class);
        var finish = act(follow,"ANSWER","提交之后删除缓存");
        assertThat(finish.session().stage()).isEqualTo("FINISHED");
        var report = service.report(user,id);
        assertThat(report.topics()).isEmpty();
        assertThat(report.entries()).isEmpty();
        assertThat(report.background().coaching().answers().getLast().trigger()).isEqualTo("商品缓存");
        assertThat(report.background().coaching().feedback().quote()).isEqualTo("删除缓存");
        assertThatThrownBy(() -> service.report(user+1000,id)).isInstanceOf(ApiException.class);
        service.removeProfile(user,true);
        assertThatThrownBy(() -> service.view(user,id)).isInstanceOf(ApiException.class);
    }

    @Test
    void unverifiableModelOutputUsesTemplateAndCanBeReviewedLater() {
        when(model.configured()).thenReturn(true);
        when(model.request(anyString(),anyString(),any(),eq(Probe.class),eq(true)))
                .thenReturn(new Probe("我没说过","虚构的经历？"));
        when(model.request(anyString(),anyString(),any(),eq(Comment.class),eq(true)))
                .thenReturn(new Comment("虚构经历","a","b","c"), new Comment("前端开发","方向明确","缺少经历","补充例子"));
        var q = service.startCoach(user,new Config("INTRO","前端开发",false,2,"不应保存"));
        assertThat(q.hint()).isBlank();
        var next = act(q,"ANSWER","我想做前端开发");
        assertThat(next.preset()).isTrue();
        assertThat(next.prompt()).doesNotContain("虚构");
        var finish = act(next,"END","");
        long id = finish.session().id();
        assertThat(finish.session().stage()).isEqualTo("FINISHED");
        var report = service.report(user,id);
        assertThat(report.background().project()).isEmpty();
        assertThat(report.background().coaching().feedback().selfCheck()).isTrue();
        assertThatThrownBy(() -> service.retryCoach(user+1000,id)).isInstanceOf(ApiException.class);
        assertThat(service.retryCoach(user,id).background().coaching().feedback().selfCheck()).isFalse();
    }

    @Test
    void skippedAndEmptySessionsNeverInventAnEvaluation() {
        var config = new Config("BEHAVIOR","软件测试",true,2,"");
        var start = service.startCoach(user,config);
        var skip = act(start,"SKIP","");
        assertThat(skip.session().answered()).isZero();
        assertThat(service.report(user,skip.session().id()).background().coaching().feedback()).isNull();
        verifyNoInteractions(model);
        var second = act(service.startCoach(user,config),"ANSWER","团队成员意见有分歧");
        var third = act(second,"ANSWER","我提议做对照测试");
        assertThat(third.followNumber()).isEqualTo(2);
        assertThat(act(third,"ANSWER","依据测试结果达成了一致").session().stage()).isEqualTo("FINISHED");
        assertThatThrownBy(() -> service.startCoach(user,new Config("TECH","Java 后端",false,2,"")))
                .isInstanceOf(ApiException.class);
    }
}
