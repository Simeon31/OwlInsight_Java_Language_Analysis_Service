package com.owlinsight.owlinsight_java_language_service.infrastructure.rag;

import org.jsoup.Jsoup;
import org.jsoup.nodes.Comment;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.jsoup.nodes.Node;
import org.jsoup.nodes.TextNode;
import org.jsoup.select.NodeTraversor;
import org.jsoup.select.NodeVisitor;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/**
 * Splits a documentation page into its sections (one per h1-h4 heading), so every chunk can carry the
 * title of the section it comes from and a link straight to it. Navigation, scripts and similar page
 * furniture are removed first; code blocks keep their line breaks. dev.java keeps its code samples in
 * HTML comments inside {@code <snippet>} elements; those are included as code.
 */
@Component
public class HtmlSectionExtractor {
    /** Page furniture on docs.oracle.com (JLS) and dev.java that is not documentation. */
    private static final String NOISE = "script, style, nav, header, footer, noscript, form, button, "
            + "#logo, .navheader, .navfooter, .toc, .learn-series-index__panel, .learn-lesson-navigation, "
            + ".learn-lesson-navigation-sentinel";
    private static final Set<String> HEADINGS = Set.of("h1", "h2", "h3", "h4");
    private static final int MIN_SECTION_LENGTH = 40;

    public record Section(String title, String url, String text) {
    }

    public List<Section> extract(String html, String pageUrl, String contentSelector) {
        Document page = Jsoup.parse(html, pageUrl);
        Element content = page.selectFirst(contentSelector);
        if (content == null) {
            content = page.body();
        }
        content.select(NOISE).remove();
        String pageTitle = page.title().isBlank() ? pageUrl : page.title().strip();

        SectionCollector collector = new SectionCollector(pageTitle, pageUrl);
        NodeTraversor.traverse(collector, content);
        collector.flush();
        return collector.sections;
    }

    private static final class SectionCollector implements NodeVisitor {
        private final String pageUrl;
        private final List<Section> sections = new ArrayList<>();
        private String title;
        private String anchor;
        private StringBuilder text = new StringBuilder();
        private Element heading; // set while inside a heading, whose text is the title, not content
        private int preDepth;

        SectionCollector(String pageTitle, String pageUrl) {
            this.title = pageTitle;
            this.pageUrl = pageUrl;
        }

        @Override
        public void head(Node node, int depth) {
            if (node instanceof Element element) {
                if (heading == null && HEADINGS.contains(element.normalName())) {
                    flush();
                    heading = element;
                    title = element.text().strip();
                    anchor = anchorOf(element);
                } else if (element.normalName().equals("pre")) {
                    preDepth++;
                    text.append('\n');
                } else if (element.normalName().equals("br")) {
                    text.append('\n');
                }
            } else if (node instanceof TextNode textNode && heading == null) {
                text.append(preDepth > 0 ? textNode.getWholeText() : textNode.text());
            } else if (node instanceof Comment comment && node.parent() instanceof Element parent
                    && parent.normalName().equals("snippet")) {
                text.append('\n').append(comment.getData().stripIndent().strip()).append('\n');
            }
        }

        @Override
        public void tail(Node node, int depth) {
            if (node instanceof Element element) {
                if (element == heading) {
                    heading = null;
                } else if (element.normalName().equals("pre")) {
                    preDepth--;
                    text.append('\n');
                } else if (element.isBlock()) {
                    text.append('\n');
                }
            }
        }

        void flush() {
            String body = text.toString().replaceAll("[ \\t\\x0B\\f]+\\n", "\n").replaceAll("\\n{3,}", "\n\n").strip();
            if (body.length() >= MIN_SECTION_LENGTH) {
                sections.add(new Section(title, anchor == null ? pageUrl : pageUrl + "#" + anchor, body));
            }
            text = new StringBuilder();
        }

        /** The heading's own id, or the name of an anchor inside it (the JLS uses {@code <a name="jls-14.4">}). */
        private static String anchorOf(Element heading) {
            if (!heading.id().isBlank()) {
                return heading.id();
            }
            Element named = heading.selectFirst("a[name], a[id]");
            if (named == null) {
                return null;
            }
            return named.hasAttr("name") ? named.attr("name") : named.id();
        }
    }
}
