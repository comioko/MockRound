package cn.mockround.interview;

import cn.mockround.ai.ModelClient;
import cn.mockround.bank.Bank.Summary;
import cn.mockround.common.ApiException;
import cn.mockround.interview.JobMatcher.*;
import org.junit.jupiter.api.Test;

import java.util.*;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class JobMatcherTest {
    final ModelClient model = mock(ModelClient.class);
    final InterviewPlanner planner = mock(InterviewPlanner.class);
    final DynamicQuestions dynamic = mock(DynamicQuestions.class);
    final JobMatcher jobs = new JobMatcher(planner, model, dynamic);

    JobMatcherTest() {
        when(planner.pool(anyString(), anyString(), any())).thenReturn(new InterviewPlanner.Pool(
                Map.of(1L, "Spring", 2L, "MySQL 索引", 3L, "Redis", 4L, "Java 集合"),
                List.of(q(1,"依赖注入"), q(1,"声明式事务"), q(2,"联合索引"), q(3,"键的过期时间"), q(4,"HashMap 的键与相等性"))));
    }

    private Summary q(long id, String concept) {
        return new Summary(id, "family", 1, id, concept, "基础", "基础", "题干");
    }

    @Test
    void scopedLocalPlanDoesNotSendOrDuplicateBroadKeywords() {
        var result = jobs.match(new Request("Java 后端", "综合",
                "Java 后端实习生，掌握 Spring 事务，要求 MySQL 联合索引，熟悉Redis 过期策略、Kafka 和 JavaScript", true));
        assertThat(result.matches()).extracting(Match::concept).containsExactly("声明式事务", "联合索引", "键的过期时间");
        assertThat(result.gaps()).containsExactlyInAnyOrder("Kafka", "JavaScript");
        verifyNoInteractions(model);
    }

    @Test
    void ignoresUngroundedTextAndInvalidIndexes() {
        when(model.configured()).thenReturn(true);
        when(model.request(anyString(),anyString(),any(),eq(Extraction.class),eq(true))).thenReturn(new Extraction(List.of(
                new Suggestion("虚构要求",1), new Suggestion("事务回滚",2), new Suggestion("不存在",17),
                new Suggestion("图数据库",0))));
        var result = jobs.match(new Request("Java 后端", "基础", "事务回滚，图数据库，不存在", false));
        assertThat(result.usedModel()).isTrue();
        assertThat(result.matches()).containsExactly(new Match(1L,"声明式事务","事务回滚"));
        assertThat(result.gaps()).containsExactly("图数据库");
    }

    @Test
    void modelCannotInventARequirementFromTheJobTitleOrMapKafkaToRedis() {
        when(model.configured()).thenReturn(true);
        when(model.request(anyString(),anyString(),any(),eq(Extraction.class),eq(true))).thenReturn(new Extraction(List.of(
                new Suggestion("Java 后端实习生",5), new Suggestion("Kafka",4), new Suggestion("Spring",1),
                new Suggestion("事务回滚",2))));
        var result = jobs.match(new Request("Java 后端","综合",
                "Java 后端实习生，熟悉 Spring 事务与事务回滚，Kafka",false));
        assertThat(result.matches()).containsExactly(new Match(1L,"声明式事务","Spring 事务"));
        assertThat(result.gaps()).containsExactly("Kafka");
    }

    @Test
    void dynamicMatchingUsesActualFocusMetadataAndNeverGuessesFromLanguageAlone() {
        when(dynamic.tracks()).thenReturn(List.of(new DynamicQuestions.Track("Python 开发", List.of(
                new DynamicQuestions.FocusOption(-101,"Python","可变默认参数","基础"),
                new DynamicQuestions.FocusOption(-101,"Python","异步任务与阻塞调用","进阶")))));
        var empty = jobs.match(new Request("Python 开发","综合","Python 开发实习生",true,"AI"));
        assertThat(empty.matches()).isEmpty();
        assertThat(empty.gaps()).isEmpty();
        var selected = jobs.match(new Request("Python 开发","综合","熟悉 Python 可变默认参数、asyncio 和 Kafka",true,"AI"));
        assertThat(selected.matches()).extracting(Match::concept).containsExactly("可变默认参数","异步任务与阻塞调用");
        assertThat(selected.gaps()).containsExactly("Kafka");
        var limited = jobs.match(new Request("Python 开发","基础","asyncio",true,"AI"));
        assertThat(limited.matches()).isEmpty();
        assertThat(limited.gaps()).containsExactly("asyncio");
        verifyNoInteractions(planner,model);
    }

    @Test
    void modelFailureFallsBackToEditableLocalMatching() {
        when(model.configured()).thenReturn(true);
        when(model.request(anyString(),anyString(),any(),eq(Extraction.class),eq(true)))
                .thenThrow(ApiException.bad("测试超时"));
        var result = jobs.match(new Request("Java 后端","综合","Redis 和 Kafka",false));
        assertThat(result.usedModel()).isFalse();
        assertThat(result.gaps()).containsExactly("Kafka");
        assertThat(result.matches()).extracting(Match::concept).containsExactly("键的过期时间");
    }
}
