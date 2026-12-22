package cn.mockround.bank;

import cn.mockround.ai.TaskLog;
import cn.mockround.common.ApiException;
import org.jsoup.Jsoup;
import org.jsoup.nodes.*;
import org.springframework.stereotype.Service;

import java.io.*;
import java.net.URI;
import java.net.http.*;
import java.time.Duration;
import java.util.*;

@Service
public class ArticleReader {
    public record Article(String title, String content, boolean truncated) {}
    static final Set<String> SITES = Set.of("javaguide.cn","xiaolincoding.com","docs.oracle.com",
            "dev.mysql.com","docs.spring.io","www.rfc-editor.org","redis.io");
    private final HttpClient client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(6))
            .followRedirects(HttpClient.Redirect.NEVER).build();
    private final TaskLog log;

    public ArticleReader(TaskLog log) { this.log = log; }

    static URI approved(String raw) {
        BankValidator.text(raw, 1000, "资料链接");
        BankValidator.url(raw);
        URI uri = URI.create(raw.split("#",2)[0]);
        if (!SITES.contains(uri.getHost()) || uri.getPort()!=-1 || uri.getQuery()!=null || uri.getPath().length()<2)
            throw ApiException.bad("暂不支持该链接，请保留原链接，粘贴有权使用的正文");
        return uri;
    }

    public Article fetch(String url) {
        URI uri = approved(url);
        long started = System.nanoTime();
        try {
            var request = HttpRequest.newBuilder(uri).timeout(Duration.ofSeconds(14))
                    .header("Accept","text/html").header("User-Agent","MockRound/1.0 (single article preview)").build();
            var res = client.send(request,HttpResponse.BodyHandlers.ofInputStream());
            try (InputStream in = res.body()) {
                if (res.statusCode()!=200 || !res.headers().firstValue("Content-Type").orElse("").startsWith("text/html"))
                    throw new IOException("Unsupported response");
                var bytes = in.readNBytes(2_000_001);
                if (bytes.length>2_000_000) throw new IOException("Article too large");
                var result = parse(Jsoup.parse(new ByteArrayInputStream(bytes),null,uri.toString()));
                log.record("资料预览","成功",started);
                return result;
            }
        } catch (IOException | InterruptedException e) {
            if (e instanceof InterruptedException) Thread.currentThread().interrupt();
            log.record("资料预览","提取失败",started);
            throw ApiException.bad("页面无法直接提取，原链接已保留，可粘贴有权使用的片段继续");
        }
    }

    static Article parse(Document document) throws IOException {
        document.select("script,style,nav,footer,aside,noscript,svg,.toc,.header-anchor,.line-numbers-wrapper,button").remove();
        Element main = document.selectFirst("article,.theme-default-content,.vp-doc,main,#content,#main-content");
        if (main==null) main = document.body();
        StringBuilder body = new StringBuilder();
        for (Element block : main.select("h1,h2,h3,h4,h5,p,li,pre,tr")) {
            if (block.parents().stream().anyMatch(p -> p.is("li,pre,tr"))) continue;
            String part = block.is("pre") ? "\n" + block.wholeText().stripTrailing() + "\n" : block.text();
            if (!part.isBlank()) body.append(block.is("li") ? "• " : "").append(part).append('\n');
        }
        String text = body.toString().strip();
        if (text.length()<50) throw new IOException("No text");
        String title = document.title().strip();
        return new Article(title.substring(0,Math.min(title.length(),180)),
                text.substring(0,Math.min(text.length(),60000)),text.length()>60000);
    }
}
