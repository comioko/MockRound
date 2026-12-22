package cn.mockround;

import cn.mockround.bank.Bank.*;
import cn.mockround.bank.BankService;
import cn.mockround.common.ApiException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

import static org.assertj.core.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
@Transactional
@EnabledIfEnvironmentVariable(named = "MOCKROUND_IT", matches = "true")
class BankIntegrationTest {
    @Autowired BankService bank;
    @Autowired MockMvc mvc;

    @Test
    void catalogHidesAnswersAndRetainsPriorVersions() throws Exception {
        Question first = bank.published(bank.catalog().getFirst().id());
        Draft d = first.draft();
        var update = new Draft(d.topicId(), d.concept(), d.difficulty(), d.kind(), d.prompt() + "请举例。", d.body());
        Question next = bank.save(first.id(), update);
        assertThat(bank.catalog()).extracting(Summary::id).contains(first.id()).doesNotContain(next.id());
        bank.review(next.id(), "PUBLISH", "交叉核对已完成", List.of());
        assertThat(bank.catalog()).extracting(Summary::id).contains(next.id()).doesNotContain(first.id());
        assertThat(bank.get(first.id()).draft()).isEqualTo(d);
        assertThat(bank.published(next.id()).revision()).isEqualTo(first.revision() + 1);
        bank.withdraw(d.body().items().getFirst().materialId());
        assertThat(bank.get(next.id()).state()).isEqualTo("DISABLED");
        assertThat(bank.sources(first).getFirst().quote()).isEmpty();
        mvc.perform(get("/api/catalog")).andExpect(status().isOk())
                .andExpect(jsonPath("$.questions[0].body").doesNotExist());
    }

    @Test
    void cannotPublishWithoutThreeScoredSamples() {
        Draft source = bank.published(bank.catalog().getFirst().id()).draft();
        Body b = source.body();
        var copy = new Draft(source.topicId(), source.concept(), source.difficulty(), source.kind(),
                source.prompt(), new Body(b.reference(), b.hint(), b.origin(), b.items(), List.of()));
        var saved = bank.save(0, copy);
        assertThatThrownBy(() -> bank.review(saved.id(), "PUBLISH", "", List.of())).isInstanceOf(ApiException.class);
    }
}
