package cn.mockround.interview;

import cn.mockround.auth.Current;
import cn.mockround.bank.BankValidator;
import cn.mockround.common.ApiException;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.text.PDFTextStripper;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.util.Map;

@RestController
@RequestMapping("/api/profile")
public class ProfileController {
    public record Profile(String title, String content) {}
    private final JdbcClient db;
    private final InterviewService interviews;

    public ProfileController(JdbcClient db, InterviewService interviews) {
        this.db = db;
        this.interviews = interviews;
    }

    @GetMapping
    Profile me() {
        return db.sql("SELECT title,content FROM project_profile WHERE user_id=?")
                .param(Current.id()).query(Profile.class).optional().orElse(new Profile("",""));
    }

    @PutMapping
    Profile save(@RequestBody Profile profile) {
        BankValidator.text(profile.title(),80,"项目名称");
        BankValidator.text(profile.content(),4000,"项目经历");
        db.sql("""
                INSERT INTO project_profile (user_id,title,content) VALUES(?,?,?)
                  ON DUPLICATE KEY UPDATE title=?,content=?
                """).params(Current.id(),profile.title(),profile.content(),profile.title(),profile.content()).update();
        return me();
    }

    @DeleteMapping
    void delete(@RequestParam(defaultValue="false") boolean clearSnapshots) {
        interviews.removeProfile(Current.id(),clearSnapshots);
    }

    @PostMapping("/extract")
    Map<String,Object> extract(@RequestPart MultipartFile file) {
        if (file.isEmpty() || file.getSize() > 5*1024*1024) throw ApiException.bad("请选择 5 MB 以内的 PDF 文件");
        try (var pdf = Loader.loadPDF(file.getBytes())) {
            if (pdf.isEncrypted() || pdf.getNumberOfPages()>12) throw ApiException.bad("请选择未加密、最多 12 页的简历");
            String raw = new PDFTextStripper().getText(pdf).replace("\u0000","").strip();
            if (raw.isBlank()) throw ApiException.bad("没有提取到文字，请粘贴项目经历");
            String filtered = raw.replaceAll("(?i)[\\w.+-]+@[\\w.-]+\\.[a-z]{2,}", "[邮箱已隐藏]")
                    .replaceAll("(?<!\\d)1[3-9]\\d{9}(?!\\d)", "[电话已隐藏]");
            return Map.of("text", filtered.substring(0,Math.min(filtered.length(),4000)),"truncated",filtered.length()>4000);
        } catch (IOException | IllegalArgumentException e) {
            throw ApiException.bad("无法读取此 PDF，请粘贴项目经历");
        }
    }
}
