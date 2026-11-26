package io.github.sujava7.eretreya.generator;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.function.Function;

import org.junit.jupiter.api.Test;

import io.github.sujava7.eretreya.core.WikiLink;
import io.github.sujava7.eretreya.generator.Views.LinkView;

class MarkdownRendererTest {

    private final MarkdownRenderer renderer = new MarkdownRenderer();

    /** Есть только заметка «Отец»; всё остальное «ещё не написано». */
    private final Function<WikiLink, LinkView> links = w -> w.target().equals("Отец")
            ? new LinkView(w.text(), "../personazhi/otets.html", false)
            : new LinkView(w.text(), null, true);

    @Test
    void викиСсылкаНаСуществующуюЗаметку() {
        assertThat(renderer.render("Так появился [[Отец]].", links))
                .isEqualTo("<p>Так появился <a href=\"../personazhi/otets.html\" class=\"wikilink\">Отец</a>.</p>\n");
    }

    @Test
    void текстСсылкиИРаздел() {
        assertThat(renderer.render("[[Отец#Имена|Создатель]]", links))
                .contains(">Создатель</a>");
    }

    @Test
    void ненаписаннаяЗаметкаСтановитсяНеактивной() {
        assertThat(renderer.render("Хранитель [[Всеобщая библиотека|библиотеки]]", links))
                .contains("<span class=\"link-missing\" title=\"Эта запись ещё не написана\">библиотеки</span>")
                .doesNotContain("<a ");
    }

    @Test
    void заголовокВНачалеУбирается() {
        assertThat(renderer.render("# Отец\n\nТекст", links)).isEqualTo("<p>Текст</p>\n");
    }

    @Test
    void пустыеРазделыШаблонаНеПоказываются() {
        String html = renderer.render("""
                # Событие
                ## Что произошло
                Текст.
                ## Как это видели современники
                ## Дословно
                ## Последствия
                """, links);
        assertThat(html).isEqualTo("<h2>Что произошло</h2>\n<p>Текст.</p>\n");
    }

    @Test
    void сырыйHtmlИОпасныеСсылкиОбезврежены() {
        String html = renderer.render("<script>alert(1)</script>\n\n[клик](javascript:alert(1))", links);
        assertThat(html).doesNotContain("<script>").doesNotContain("javascript:");
    }

    @Test
    void комментарииObsidianНеПопадаютНаСайт() {
        assertThat(renderer.render("Видно %%тайна мастера%% всем", links))
                .isEqualTo("<p>Видно  всем</p>\n");
    }

    @Test
    void вКодеСсылкиНеТрогаются() {
        assertThat(renderer.render("```\n[[Отец]]\n```", links)).contains("[[Отец]]");
    }
}
