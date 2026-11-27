package io.github.sujava7.eretreya.generator;

import java.util.List;

/**
 * Данные для шаблонов Thymeleaf («модели представления»).
 *
 * <p>Шаблоны не знают ничего про хранилище и ссылки — только про уже готовые строки и списки.
 * Вся логика (что показать, куда ведёт ссылка, как отсортировать) живёт в {@link SiteGenerator},
 * её удобно тестировать на Java, а не в HTML.
 *
 * <p>Записи публичные, потому что Thymeleaf обращается к ним через рефлексию ({@code ${page.title()}}).
 */
public final class Views {

    private Views() {
    }

    /**
     * Ссылка или просто текст.
     *
     * @param href    куда ведёт; {@code null} — не ссылка
     * @param missing {@code true} — ссылка на ещё не написанную (или скрытую) заметку: показываем неактивной
     */
    public record LinkView(String text, String href, boolean missing) {
        public static LinkView text(String text) {
            return new LinkView(text, null, false);
        }
    }

    /** Пункт меню. */
    public record NavItem(String label, String href, boolean active) {
    }

    /**
     * Пункт верхнего меню: либо ссылка ({@code href}), либо группа со списком ({@code items}).
     *
     * @param active в этом пункте (или в его группе) — текущая страница
     */
    public record NavEntry(String label, String href, boolean active, List<NavItem> items) {
        public boolean group() {
            return !items.isEmpty();
        }
    }

    /** Строка в карточке заметки: «Место: Лес вокруг Целеста». */
    public record Fact(String label, List<LinkView> values) {
    }

    /** Элемент списка: событие, персонаж и т. п. */
    public record Item(LinkView link, String meta, String summary, boolean great,
                       String filters, String search) {
    }

    /** Блок на странице: заголовок и список. */
    public record Section(String title, List<Item> items) {
    }

    /** Фильтр-список над перечнем: ключ из {@link Item#filters()}, подпись и варианты. */
    public record Filter(String key, String label, List<String> options) {
    }

    /** Страница одной заметки. */
    public record NotePage(String title, String typeLabel, boolean apocrypha, List<Fact> facts,
                           String bodyHtml, List<Section> sections) {
    }

    /** Страница-перечень (персонажи, места, творчество…). */
    public record ListPage(String title, String intro, List<Filter> filters, boolean search,
                           List<Section> groups) {
    }

    /** Лента хронологии: эпохи → годы → события. */
    public record ChronologyPage(List<EpochGroup> epochs, List<Filter> filters, int total) {
    }

    /** @param span годы эпохи текстом, например «0 — идёт сейчас» */
    public record EpochGroup(LinkView title, String span, List<YearGroup> years) {
    }

    public record YearGroup(String label, List<Item> items) {
    }

    /** Главная. */
    public record IndexPage(LinkView epoch, Integer year, String nowHtml, List<Item> latest) {
    }
}
