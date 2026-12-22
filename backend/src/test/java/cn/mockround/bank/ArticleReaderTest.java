package cn.mockround.bank;

import cn.mockround.common.ApiException;
import org.jsoup.Jsoup;
import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.*;

class ArticleReaderTest {
    @Test
    void preservesCodeAndDropsNavigation() throws Exception {
        var result = ArticleReader.parse(Jsoup.parse("""
                <html><title>示例</title><main><nav>导航</nav><h2>题干</h2>
                <p>示例输入为一个集合，程序首先得到集合的第一个元素，然后输出这个元素的内容。</p>
                <pre>String s = list.getFirst();
                System.out.println(s);</pre></main></html>
                """));
        assertThat(result.title()).isEqualTo("示例");
        assertThat(result.content()).contains("getFirst();\nSystem.out").doesNotContain("导航");
    }

    @Test
    void supportsOnlyKnownPublicArticleSources() {
        assertThat(ArticleReader.approved("https://javaguide.cn/java/intro.html#title").getPath()).isEqualTo("/java/intro.html");
        assertThatThrownBy(()-> ArticleReader.approved("https://example.com/article")).isInstanceOf(ApiException.class);
    }
}
