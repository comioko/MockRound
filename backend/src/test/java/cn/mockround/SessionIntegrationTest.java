package cn.mockround;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
@Transactional
@EnabledIfEnvironmentVariable(named = "MOCKROUND_IT", matches = "true")
class SessionIntegrationTest {
    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;

    @Test
    void studentCannotSetRoleAndLogoutRevokesBearer() throws Exception {
        var name = "student_" + UUID.randomUUID().toString().substring(0, 8);
        var body = """
                {"username":"%s","password":"%s","displayName":"测试同学","role":"ADMIN"}
                """.formatted(name, UUID.randomUUID());
        var registration = mvc.perform(post("/api/auth/register").contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isOk()).andExpect(jsonPath("$.user.role").value("STUDENT"))
                .andExpect(jsonPath("$.user.passwordHash").doesNotExist()).andReturn();
        var bearer = "Bearer " + json.readTree(registration.getResponse().getContentAsByteArray()).path("token").asText();
        mvc.perform(get("/api/auth/me")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/auth/me").header("Authorization", bearer)).andExpect(status().isOk());
        mvc.perform(get("/api/admin/accounts").header("Authorization", bearer)).andExpect(status().isForbidden());
        mvc.perform(post("/api/auth/logout").header("Authorization", bearer)).andExpect(status().isOk());
        mvc.perform(get("/api/auth/me").header("Authorization", bearer)).andExpect(status().isUnauthorized());
        mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isOk()).andExpect(jsonPath("$.user.username").value(name));
    }
}
