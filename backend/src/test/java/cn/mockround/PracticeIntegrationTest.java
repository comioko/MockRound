package cn.mockround;

import cn.mockround.bank.BankService;
import cn.mockround.auth.AccountMapper;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
@Transactional
@EnabledIfEnvironmentVariable(named = "MOCKROUND_IT", matches = "true")
class PracticeIntegrationTest {
    @Autowired BankService bank;
    @Autowired AccountMapper accounts;
    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;

    @Test
    void retriesDoNotDuplicateAnswersAndOnlyOwnerCanRate() throws Exception {
        long questionId = bank.catalog().getFirst().id();
        var actor = jwt().jwt(j -> j.subject(accounts.byUsername("admin").id.toString()));
        var body = """
                {"mode":"SELF","answer":"我认为相等的键会覆盖","usedHint":true,"requestId":"%s"}
                """.formatted(UUID.randomUUID());
        var request = post("/api/practice/" + questionId).with(actor).contentType(MediaType.APPLICATION_JSON).content(body);
        var first = mvc.perform(request).andExpect(status().isOk())
                .andExpect(jsonPath("$.explanation.sources[0].quote").isNotEmpty()).andReturn();
        long id = json.readTree(first.getResponse().getContentAsByteArray()).path("id").asLong();
        mvc.perform(request).andExpect(status().isOk()).andExpect(jsonPath("$.id").value(id));
        String rating = "/api/practice/attempts/" + id + "/rating";
        String value = "{\"value\":\"REVIEW\"}";
        mvc.perform(put(rating).with(jwt().jwt(j -> j.subject("999999999")))
                .contentType(MediaType.APPLICATION_JSON).content(value)).andExpect(status().isNotFound());
        mvc.perform(put(rating).with(actor).contentType(MediaType.APPLICATION_JSON).content(value))
                .andExpect(status().isOk()).andExpect(jsonPath("$.selfRating").value("REVIEW"));
        mvc.perform(get("/api/progress").with(actor)).andExpect(status().isOk())
                .andExpect(jsonPath("$[?(@.review==true)]").isNotEmpty());
        bank.review(questionId,"DISABLE","示例题已勘误",java.util.List.of(0));
        mvc.perform(get("/api/practice/history").with(actor)).andExpect(status().isOk())
                .andExpect(jsonPath("$[0].id").value(questionId));
        mvc.perform(get("/api/practice/"+questionId).with(actor)).andExpect(status().isOk())
                .andExpect(jsonPath("$[0].correction").value("示例题已勘误"));
        mvc.perform(get("/api/practice/"+questionId).with(jwt().jwt(j->j.subject("999999999"))))
                .andExpect(status().isNotFound());
    }
}
