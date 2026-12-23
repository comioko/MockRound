package cn.mockround.bank;

import cn.mockround.bank.Bank.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.annotation.Transactional;

import java.util.*;
import java.util.stream.Collectors;
import static org.assertj.core.api.Assertions.*;

@SpringBootTest
@Transactional
@EnabledIfEnvironmentVariable(named = "MOCKROUND_IT", matches = "true")
class CuratedBankIntegrationTest {
    @Autowired CuratedBank curated;
    @Autowired BankService bank;
    @Autowired JdbcClient db;

    @Test
    void repeatedImportChangesNothingAndEveryNewExampleIsPublishedWithSources() throws Exception {
        var before = bank.all();
        var materials = bank.materials();
        var topics = bank.topics();
        curated.load();
        assertThat(bank.all()).isEqualTo(before);
        assertThat(bank.materials()).isEqualTo(materials);
        assertThat(bank.topics()).isEqualTo(topics);
        assertThat(db.sql("SELECT COUNT(*) FROM seed_log WHERE name=?").param(CuratedBank.BATCH).query(Integer.class).single()).isEqualTo(1);
        var byTopic = topics.stream().collect(Collectors.toMap(Topic::name,Topic::id));
        for (var e : CuratedBankTest.examples()) {
            var matching = before.stream().filter(q -> q.prompt().equals(e.prompt())).toList();
            assertThat(matching).as(e.key()).hasSize(1);
            var q = matching.getFirst();
            assertThat(q.topicId()).isEqualTo(byTopic.get(e.topic()));
            assertThat(q.state()).isEqualTo("PUBLISHED");
            assertThat(q.body().origin()).contains(e.key(),"自编教学题");
            assertThat(q.body().trials()).hasSize(3);
            assertThat(bank.sources(q)).allSatisfy(s -> {
                assertThat(s.url()).isEqualTo(e.url());
                assertThat(s.withdrawn()).isFalse();
                assertThat(s.quote()).isNotBlank();
            });
        }
        for (String topic : List.of("JavaScript","Vue","浏览器与网络"))
            assertThat(topics.stream().filter(t -> t.name().equals(topic)).findFirst().orElseThrow().directions()).isEqualTo("前端开发");
        assertThat(topics.stream().filter(t -> t.name().equals("数据库事务")).findFirst().orElseThrow().supports("数据库开发")).isTrue();
    }
}
