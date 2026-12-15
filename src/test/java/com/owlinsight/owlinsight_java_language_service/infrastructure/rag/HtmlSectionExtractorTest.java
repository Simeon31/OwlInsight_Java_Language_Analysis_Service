package com.owlinsight.owlinsight_java_language_service.infrastructure.rag;

import com.owlinsight.owlinsight_java_language_service.infrastructure.rag.HtmlSectionExtractor.Section;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class HtmlSectionExtractorTest {
    private final HtmlSectionExtractor extractor = new HtmlSectionExtractor();

    @Test
    void splitsJlsStylePagesIntoLinkedSections() {
        String html = """
                <html><head><title>Chapter 14. Blocks and Statements</title></head><body>
                <div class="navheader">Prev Next</div>
                <h2 class="title"><a name="jls-14.4"></a>14.4. Local Variable Declarations</h2>
                <p>A local variable declaration statement declares one or more local variable names.</p>
                <pre>int x = 5;
                int y = 6;</pre>
                <h2 class="title"><a name="jls-14.9"></a>14.9. The if Statement</h2>
                <p>The if statement allows conditional execution of a statement or a conditional choice.</p>
                <div class="navfooter">Prev Next</div>
                </body></html>
                """;

        List<Section> sections = extractor.extract(html, "https://docs.example/jls-14.html", "body");

        assertThat(sections).extracting(Section::title)
                .containsExactly("14.4. Local Variable Declarations", "14.9. The if Statement");
        assertThat(sections.getFirst().url()).isEqualTo("https://docs.example/jls-14.html#jls-14.4");
        assertThat(sections.getFirst().text()).contains("int x = 5;\nint y = 6;").doesNotContain("Prev Next");
        assertThat(sections.get(1).text()).doesNotContain("Prev Next");
    }

    @Test
    void usesTheContentSelectorAndHeadingIds() {
        String html = """
                <html><head><title>Variables</title></head><body>
                <nav>Menu menu menu menu menu menu menu menu menu menu</nav>
                <div class="learn-article">
                <h2 id="naming">Naming Variables</h2>
                <p>Variable names are case-sensitive. A variable's name can be any legal identifier.</p>
                <p><readonly-code-editor lang-type="java"><snippet>
                    <!--
                    int gear = 1;
                    -->
                </snippet></readonly-code-editor></p>
                </div></body></html>
                """;

        List<Section> sections = extractor.extract(html, "https://dev.example/variables/", "div.learn-article");

        assertThat(sections).singleElement().satisfies(section -> {
            assertThat(section.title()).isEqualTo("Naming Variables");
            assertThat(section.url()).isEqualTo("https://dev.example/variables/#naming");
            assertThat(section.text()).startsWith("Variable names are case-sensitive").contains("int gear = 1;");
        });
    }
}
