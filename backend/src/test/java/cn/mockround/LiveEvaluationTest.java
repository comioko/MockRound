package cn.mockround;

import cn.mockround.ai.*;
import cn.mockround.bank.BankService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import java.util.List;
import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
@EnabledIfEnvironmentVariable(named = "MOCKROUND_LIVE_AI", matches = "true")
class LiveEvaluationTest {
    @Autowired BankService bank;
    @Autowired GradingService grading;

    @Test
    void partialAnswerTriggersTargetedFollowUp() {
        var sample = bank.catalog().stream().filter(q -> q.prompt().contains("连续两次以 null")).findFirst().orElseThrow();
        var q = bank.published(sample.id());
        var grade = grading.evaluate(q,List.of(new Evaluation.Turn(q.prompt(), "允许使用 null 作为键。")),false,true);
        var score = grading.display(q,grade,false);
        assertThat(score.score()).isEqualTo(1);
        assertThat(score.max()).isEqualTo(2);
        assertThat(score.items().getLast().status()).isEqualTo("未提及");
        var next = GradingService.next(q,grade,java.util.Set.of());
        assertThat(next).isNotNull();
        assertThat(next.index()).isEqualTo(1);
        assertThat(next.question()).isNotBlank();
    }
}
