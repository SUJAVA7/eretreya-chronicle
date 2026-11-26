package io.github.sujava7.eretreya.generator;

import java.net.URLDecoder;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.regex.MatchResult;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.commonmark.Extension;
import org.commonmark.ext.gfm.tables.TablesExtension;
import org.commonmark.node.AbstractVisitor;
import org.commonmark.node.CustomNode;
import org.commonmark.node.Heading;
import org.commonmark.node.Link;
import org.commonmark.node.Node;
import org.commonmark.parser.Parser;
import org.commonmark.parser.PostProcessor;
import org.commonmark.renderer.NodeRenderer;
import org.commonmark.renderer.html.HtmlNodeRendererContext;
import org.commonmark.renderer.html.HtmlRenderer;
import org.commonmark.renderer.html.HtmlWriter;

import io.github.sujava7.eretreya.core.WikiLink;
import io.github.sujava7.eretreya.generator.Views.LinkView;

/**
 * Markdown заметки → HTML, с поддержкой вики-ссылок Obsidian.
 *
 * <p>Как устроены вики-ссылки. CommonMark про {@code [[…]]} ничего не знает, поэтому в три шага:
 * <ol>
 *   <li>До разбора заменяем {@code [[Цель|текст]]} на обычную ссылку Markdown
 *       {@code [текст](<wiki:Цель>)} — её парсер разберёт сам, вместе с жирным шрифтом внутри и т. п.</li>
 *   <li>После разбора ({@link PostProcessor}) находим ссылки с адресом {@code wiki:} и меняем их
 *       на свой узел {@link WikiLinkNode}.</li>
 *   <li>При выводе HTML свой узел рисуем как {@code <a>}, если заметка есть, или как неактивный
 *       {@code <span>}, если её ещё не написали.</li>
 * </ol>
 *
 * <p>Безопасность: сырой HTML внутри заметок экранируется ({@code escapeHtml}), опасные адреса
 * вроде {@code javascript:} вырезаются ({@code sanitizeUrls}). Это важно, потому что позже в
 * хранилище будут попадать и тексты игроков.
 */
public final class MarkdownRenderer {

    /** Комментарии Obsidian {@code %%…%%}: в режиме чтения их не видно — и на сайте не должно быть. */
    private static final Pattern COMMENT = Pattern.compile("%%.*?%%", Pattern.DOTALL);
    /** {@code ![[…]]} — встраивание картинки или заметки, {@code [[…]]} — ссылка. */
    private static final Pattern LINK_OR_EMBED = Pattern.compile("(!?)" + WikiLink.PATTERN.pattern());
    private static final String WIKI_SCHEME = "wiki:";

    private final List<Extension> extensions = List.of(TablesExtension.create());
    private final Parser parser = Parser.builder()
            .extensions(extensions)
            .postProcessor(MarkdownRenderer::replaceWikiLinks)
            .build();

    /**
     * @param markdown текст заметки
     * @param links    куда ведёт каждая вики-ссылка (решает генератор, он знает адреса страниц)
     */
    public String render(String markdown, Function<WikiLink, LinkView> links) {
        Node document = parser.parse(prepare(markdown));
        // Заголовок «# Название» в начале заметки дублирует заголовок страницы — убираем
        if (document.getFirstChild() instanceof Heading h && h.getLevel() == 1) {
            h.unlink();
        }
        removeEmptySections(document);
        HtmlRenderer renderer = HtmlRenderer.builder()
                .extensions(extensions)
                .escapeHtml(true)
                .sanitizeUrls(true)
                .nodeRendererFactory(context -> new WikiLinkRenderer(context, links))
                .build();
        return renderer.render(document);
    }

    /**
     * Убирает заголовки пустых разделов: шаблон события содержит «## Дословно» и т. п., и если раздел
     * не заполнили, на сайте не должно торчать голое «Дословно». Раздел пуст, если сразу за заголовком
     * идёт заголовок того же или более высокого уровня, или текст кончился. Идём с конца, чтобы
     * цепочка пустых разделов подряд удалилась целиком.
     */
    private static void removeEmptySections(Node document) {
        Node node = document.getLastChild();
        while (node != null) {
            Node previous = node.getPrevious();
            if (node instanceof Heading h) {
                Node next = h.getNext();
                if (next == null || next instanceof Heading n && n.getLevel() <= h.getLevel()) {
                    h.unlink();
                }
            }
            node = previous;
        }
    }

    /** Шаг 1: комментарии долой, {@code [[…]]} → {@code [текст](<wiki:…>)}. Код в ``` не трогаем. */
    static String prepare(String markdown) {
        String text = COMMENT.matcher(markdown).replaceAll("");
        StringBuilder out = new StringBuilder();
        boolean inFence = false;
        for (String line : text.split("\n", -1)) {
            String trimmed = line.stripLeading();
            if (trimmed.startsWith("```") || trimmed.startsWith("~~~")) {
                inFence = !inFence;
            }
            if (!inFence) {
                line = LINK_OR_EMBED.matcher(line).replaceAll(MarkdownRenderer::toMarkdownLink);
            }
            out.append(line).append('\n');
        }
        return out.toString();
    }

    private static String toMarkdownLink(MatchResult m) {
        if (!m.group(1).isEmpty()) {
            // Встраивания картинок поддержим позже; пока просто убираем, чтобы не торчал «![[…]]»
            return "";
        }
        WikiLink link = new WikiLink(m.group(2), m.group(3), m.group(4));
        String destination = WIKI_SCHEME + URLEncoder.encode(link.target(), StandardCharsets.UTF_8)
                + (link.section() == null ? "" : "/" + URLEncoder.encode(link.section(), StandardCharsets.UTF_8));
        return Matcher.quoteReplacement("[" + escapeMarkdown(link.text()) + "](<" + destination + ">)");
    }

    /** Любой ASCII-знак препинания в Markdown можно экранировать обратной косой чертой. */
    private static String escapeMarkdown(String s) {
        StringBuilder sb = new StringBuilder();
        for (char c : s.toCharArray()) {
            if (c < 128 && !Character.isLetterOrDigit(c) && !Character.isWhitespace(c)) {
                sb.append('\\');
            }
            sb.append(c);
        }
        return sb.toString();
    }

    /** Шаг 2: обычные ссылки с адресом {@code wiki:} → {@link WikiLinkNode}. */
    private static Node replaceWikiLinks(Node document) {
        List<Link> found = new ArrayList<>();
        document.accept(new AbstractVisitor() {
            @Override
            public void visit(Link link) {
                if (link.getDestination().startsWith(WIKI_SCHEME)) {
                    found.add(link);
                }
                visitChildren(link);
            }
        });
        // Меняем узлы уже после обхода: менять дерево прямо во время обхода — верный способ что-то пропустить
        for (Link link : found) {
            String[] parts = link.getDestination().substring(WIKI_SCHEME.length()).split("/", 2);
            String target = URLDecoder.decode(parts[0], StandardCharsets.UTF_8);
            String section = parts.length > 1 ? URLDecoder.decode(parts[1], StandardCharsets.UTF_8) : null;
            WikiLinkNode node = new WikiLinkNode(new WikiLink(target, section, null));
            Node child = link.getFirstChild();
            while (child != null) {
                Node next = child.getNext();
                node.appendChild(child);
                child = next;
            }
            link.insertAfter(node);
            link.unlink();
        }
        return document;
    }

    /** Узел дерева Markdown «вики-ссылка». Текст ссылки — его дочерние узлы. */
    static final class WikiLinkNode extends CustomNode {
        final WikiLink link;

        WikiLinkNode(WikiLink link) {
            this.link = link;
        }
    }

    /** Шаг 3: вывод {@link WikiLinkNode} в HTML. */
    private static final class WikiLinkRenderer implements NodeRenderer {
        private final HtmlNodeRendererContext context;
        private final HtmlWriter html;
        private final Function<WikiLink, LinkView> links;

        WikiLinkRenderer(HtmlNodeRendererContext context, Function<WikiLink, LinkView> links) {
            this.context = context;
            this.html = context.getWriter();
            this.links = links;
        }

        @Override
        public Set<Class<? extends Node>> getNodeTypes() {
            return Set.of(WikiLinkNode.class);
        }

        @Override
        public void render(Node node) {
            LinkView view = links.apply(((WikiLinkNode) node).link);
            boolean active = view.href() != null;
            // LinkedHashMap, а не Map.of: порядок атрибутов должен быть одинаковым при каждой сборке
            if (active) {
                Map<String, String> attrs = new LinkedHashMap<>();
                attrs.put("href", context.encodeUrl(view.href()));
                attrs.put("class", "wikilink");
                html.tag("a", attrs);
            } else if (view.missing()) {
                Map<String, String> attrs = new LinkedHashMap<>();
                attrs.put("class", "link-missing");
                attrs.put("title", "Эта запись ещё не написана");
                html.tag("span", attrs);
            } else {
                html.tag("span");
            }
            Node child = node.getFirstChild();
            while (child != null) {
                Node next = child.getNext();
                context.render(child);
                child = next;
            }
            html.tag(active ? "/a" : "/span");
        }
    }
}
