package cn.mockround;

import cn.mockround.auth.AccountMapper;
import org.apache.pdfbox.pdmodel.*;
import org.apache.pdfbox.pdmodel.font.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import java.io.ByteArrayOutputStream;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;
import static org.hamcrest.Matchers.*;

@SpringBootTest
@AutoConfigureMockMvc
@Transactional
@EnabledIfEnvironmentVariable(named = "MOCKROUND_IT", matches = "true")
class ProfileIntegrationTest {
    @Autowired MockMvc mvc;
    @Autowired AccountMapper accounts;

    @Test
    void previewDoesNotSaveTheOriginalResumeAndOnlyOwnerCanSeeConfirmedContent() throws Exception {
        var actor = jwt().jwt(j -> j.subject(accounts.byUsername("admin").id.toString()));
        byte[] bytes;
        try (var doc = new PDDocument(); var out = new ByteArrayOutputStream()) {
            var page = new PDPage();
            doc.addPage(page);
            try (var text = new PDPageContentStream(doc,page)) {
                text.beginText();
                text.setFont(new PDType1Font(Standard14Fonts.FontName.HELVETICA),12);
                text.newLineAtOffset(40,640);
                text.showText("Test project Java Vue learner@example.org");
                text.endText();
            }
            doc.save(out);
            bytes = out.toByteArray();
        }
        var file = new MockMultipartFile("file","resume.pdf","application/pdf",bytes);
        mvc.perform(multipart("/api/profile/extract").file(file).with(actor))
                .andExpect(status().isOk()).andExpect(jsonPath("$.text",containsString("Java Vue")))
                .andExpect(jsonPath("$.text",not(containsString("learner@example.org"))));
        mvc.perform(put("/api/profile").with(actor).contentType(MediaType.APPLICATION_JSON)
                .content("{\"title\":\"课程管理\",\"content\":\"Java Vue\"}")).andExpect(status().isOk());
        mvc.perform(get("/api/profile").with(jwt().jwt(j->j.subject("999999999"))))
                .andExpect(status().isOk()).andExpect(jsonPath("$.content").value(""));
        mvc.perform(delete("/api/profile?clearSnapshots=true").with(actor)).andExpect(status().isOk());
        mvc.perform(get("/api/profile").with(actor)).andExpect(jsonPath("$.content").value(""));
    }
}
