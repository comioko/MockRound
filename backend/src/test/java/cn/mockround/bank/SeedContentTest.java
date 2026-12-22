package cn.mockround.bank;

import cn.mockround.common.Json;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.ClassPathResource;

import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.stream.Collectors;

import static org.assertj.core.api.Assertions.*;

class SeedContentTest {
    @Test
    void everyConceptOffersAnotherPromptAndEveryItemHasTwoFollowUpStrategies() throws Exception {
        var examples = new ArrayList<SeedBank.Example>();
        for (String file : List.of("questions.json","questions-extension.json")) {
            var text = new ClassPathResource(file).getContentAsString(StandardCharsets.UTF_8);
            examples.addAll(new Json(new ObjectMapper()).list(text,SeedBank.Example.class));
        }
        assertThat(examples).hasSizeGreaterThanOrEqualTo(40);
        assertThat(examples).extracting(SeedBank.Example::prompt).doesNotHaveDuplicates();
        var counts = examples.stream().collect(Collectors.groupingBy(e -> e.topicId()+"/"+e.concept(),Collectors.counting()));
        assertThat(counts.values()).allMatch(n -> n>=2);
        for (var e : examples) {
            assertThat(e.points()).hasSizeGreaterThanOrEqualTo(2);
            if (e.url().isBlank()) assertThat(e.title()).contains("自编规格");
            else BankValidator.url(e.url());
            for (var it : e.points()) {
                assertThat(it.answer()).isNotBlank().isNotEqualTo(it.mistake());
                assertThat(it.followUp()).endsWith("？").isNotEqualTo(it.clarify());
                assertThat(it.clarify()).endsWith("？");
            }
        }
    }
}
