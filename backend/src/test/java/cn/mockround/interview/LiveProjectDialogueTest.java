package cn.mockround.interview;

import cn.mockround.ai.ModelClient;
import cn.mockround.interview.Interview.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import java.util.*;
import static org.assertj.core.api.Assertions.*;

/** Opt-in smoke check: exactly two provider calls with synthetic student text, no student records. */
@SpringBootTest
@EnabledIfEnvironmentVariable(named = "MOCKROUND_LIVE_PROJECT", matches = "true")
class LiveProjectDialogueTest {
    @Autowired ProjectDialogue dialogue;
    @Autowired ModelClient model;

    @Test
    void twoProjectFollowUpsUseActualConfirmedStudentWords() {
        assertThat(model.configured()).as("需要本地文本模型配置").isTrue();
        String background = "虚构的教学项目：校园二手交易平台，Spring Boot、MySQL、Redis。";
        String first = "我们开发了校园二手交易平台，使用 Redis 优化了查询性能。";
        String second = "我主要负责商品详情的缓存设计。";
        var opening = new ProjectDialogue.State(List.of(),"请介绍一个你负责的项目，以及你做过的技术决策？","","");
        var state = answer(opening,first);
        var follow = dialogue.next("Java 后端",background,2,state,true);
        assertThat(follow.outcome()).isEqualTo("FOLLOW_UP");
        assertThat(first).contains(follow.trigger());
        assertThat(follow.prompt()).isNotBlank();
        System.out.println("[LIVE PROJECT] 第一问：" + follow.prompt() + " 原话：" + follow.trigger());
        var next = dialogue.next("Java 后端",background,2,answer(follow,second),true);
        assertThat(next.outcome()).isEqualTo("FOLLOW_UP");
        assertThat(second).contains(next.trigger());
        assertThat(next.prompt()).isNotEqualTo(follow.prompt());
        assertThat(next.answers()).extracting(Answer::text).containsExactly(first,second);
        System.out.println("[LIVE PROJECT] 第二问：" + next.prompt() + " 原话：" + next.trigger());
    }

    private ProjectDialogue.State answer(ProjectDialogue.State state, String text) {
        var round = UUID.randomUUID();
        return state.answer(new Submit(round,"ANSWER",text,"TEXT"),round.toString());
    }
}
