package cn.mockround.bank;

import cn.mockround.common.Json;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.ClassPathResource;

import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.stream.Collectors;
import static cn.mockround.bank.Bank.*;
import static org.assertj.core.api.Assertions.*;

class CuratedBankTest {
    static List<CuratedBank.Example> examples() throws Exception {
        var all = new ArrayList<CuratedBank.Example>();
        for (String file : CuratedBank.FILES)
            all.addAll(new Json(new ObjectMapper()).list(
                    new ClassPathResource(file).getContentAsString(StandardCharsets.UTF_8),CuratedBank.Example.class));
        return all;
    }

    @Test
    void publishedTeachingBatchHasSourcesNaturalSamplesAndComparablePairs() throws Exception {
        var all = examples();
        assertThat(all).hasSize(64);
        assertThat(all).extracting(CuratedBank.Example::key).doesNotHaveDuplicates();
        assertThat(all).extracting(CuratedBank.Example::prompt).doesNotHaveDuplicates();
        var topics = new HashSet<>(List.of("Java 集合","MySQL 索引","计算机网络","Java 并发","Spring","Redis","软件测试"));
        topics.addAll(CuratedBank.TOPICS.stream().map(Topic::name).toList());
        Set<String> old = new HashSet<>();
        for (String file : List.of("questions.json","questions-extension.json")) {
            var rows = new Json(new ObjectMapper()).list(new ClassPathResource(file).getContentAsString(StandardCharsets.UTF_8),SeedBank.Example.class);
            rows.forEach(e -> old.add(e.prompt()));
        }
        for (var e : all) {
            assertThat(e.key()).matches("(BE|FE|DT)\\d{2}");
            assertThat(topics).contains(e.topic());
            assertThat(old).doesNotContain(e.prompt());
            assertThat(e.points()).hasSizeBetween(2,4);
            BankValidator.url(e.url());
            assertThat(e.url()).startsWith("https://");
            assertThat(e.title()).isNotBlank();
            if (e.inspiration()!=null) for (var ref : e.inspiration()) {
                BankValidator.url(ref.url());
                assertThat(ref.title()).isNotBlank();
            }
            var content = String.join("\n",e.points().stream().map(SeedBank.Point::answer).toList());
            var material = new Material(123,"test",1,1,e.title(),e.url(),"自编摘要",content,"ACTIVE",null);
            var body = CuratedBank.body(e,material.id());
            assertThatCode(() -> BankValidator.draft(new Draft(1,e.concept(),e.difficulty(),e.kind(),e.prompt(),body),
                    Map.of(material.id(),material),true)).as(e.key()).doesNotThrowAnyException();
            for (var item : e.points()) {
                assertThat(item.answer()).as(e.key()).isNotBlank().isNotEqualTo(item.mistake());
                assertThat(item.followUp()).as(e.key()).endsWith("？").isNotEqualTo(item.clarify());
                assertThat(item.clarify()).as(e.key()).endsWith("？");
            }
            assertThat(e.trials()).extracting(Trial::type).containsExactlyInAnyOrder("完整","部分正确","典型错误");
            var full = e.trials().stream().filter(t -> t.type().equals("完整")).findFirst().orElseThrow();
            assertThat(full.answer()).as(e.key()+"应使用独立口语样例").isNotEqualTo(body.reference());
        }
        var pairs = all.stream().collect(Collectors.groupingBy(e -> e.topic()+"/"+e.concept()));
        assertThat(pairs).hasSize(32);
        pairs.forEach((key,pair) -> {
            assertThat(pair).as(key).hasSize(2);
            assertThat(pair).extracting(CuratedBank.Example::difficulty).as(key).containsOnly(pair.getFirst().difficulty());
            assertThat(pair.getFirst().points()).as(key).hasSameSizeAs(pair.getLast().points());
        });
    }
}
