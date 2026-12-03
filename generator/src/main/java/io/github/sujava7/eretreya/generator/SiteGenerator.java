package io.github.sujava7.eretreya.generator;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.stream.Stream;

import org.thymeleaf.TemplateEngine;
import org.thymeleaf.context.Context;
import org.thymeleaf.templatemode.TemplateMode;
import org.thymeleaf.templateresolver.ClassLoaderTemplateResolver;

import io.github.sujava7.eretreya.core.BuildWarning;
import io.github.sujava7.eretreya.core.Chronology;
import io.github.sujava7.eretreya.core.CreationKind;
import io.github.sujava7.eretreya.core.Importance;
import io.github.sujava7.eretreya.core.Note;
import io.github.sujava7.eretreya.core.NoteType;
import io.github.sujava7.eretreya.core.PlayedBy;
import io.github.sujava7.eretreya.core.Vault;
import io.github.sujava7.eretreya.core.WikiLink;
import io.github.sujava7.eretreya.generator.Views.ChronologyPage;
import io.github.sujava7.eretreya.generator.Views.EpochGroup;
import io.github.sujava7.eretreya.generator.Views.Fact;
import io.github.sujava7.eretreya.generator.Views.Filter;
import io.github.sujava7.eretreya.generator.Views.IndexPage;
import io.github.sujava7.eretreya.generator.Views.Item;
import io.github.sujava7.eretreya.generator.Views.LinkView;
import io.github.sujava7.eretreya.generator.Views.ListPage;
import io.github.sujava7.eretreya.generator.Views.NavItem;
import io.github.sujava7.eretreya.generator.Views.NotePage;
import io.github.sujava7.eretreya.generator.Views.Section;
import io.github.sujava7.eretreya.generator.Views.YearGroup;

/**
 * Собирает сайт: по странице на каждую открытую заметку, перечни разделов, ленту хронологии и главную.
 *
 * <p>Устройство адресов: перечни лежат в корне ({@code personazhi.html}), страницы заметок — в папках
 * разделов ({@code personazhi/volarius.html}). Все ссылки относительные ({@code ../mesta/tselest.html}),
 * поэтому сайт работает и с диска, и по адресу {@code sujava7.github.io/eretreya-chronicle/}.
 */
public final class SiteGenerator {

    /** Файл-метка в папке сайта: по нему понимаем, что папку можно очистить перед сборкой. */
    static final String MARKER = ".eretreya-site";
    private static final List<String> ASSETS = List.of(
            "style.css", "fonts.css", "seasons.css", "chronicle.js", "scenery.js", "seasons.js", "timeline.js", "propose.js",
            "account.js", "mine.js");

    /**
     * Шрифты из WebJars (пакеты Fontsource): пакет → файлы без «-кириллица/латиница.woff2».
     * Берём только нужные начертания, а не все девять толщин.
     */
    private static final Map<String, List<String>> FONTS = Map.of(
            "fontsource__alegreya", List.of("alegreya-%s-400-normal", "alegreya-%s-400-italic",
                    "alegreya-%s-700-normal", "alegreya-%s-700-italic"),
            "fontsource__alegreya-sc", List.of("alegreya-sc-%s-400-normal", "alegreya-sc-%s-700-normal"),
            "fontsource__jetbrains-mono", List.of("jetbrains-mono-%s-400-normal"));

    /**
     * Модули D3 для линии времени в порядке зависимостей: каждый следующий опирается на предыдущие.
     * Склеиваем их в один файл assets/d3-zoom.min.js — один запрос вместо девяти.
     */
    private static final List<String> D3_MODULES = List.of(
            "d3-dispatch", "d3-selection", "d3-timer", "d3-color", "d3-interpolate",
            "d3-ease", "d3-transition", "d3-drag", "d3-zoom");

    /** Папка раздела для каждого типа заметки. У «Сейчас» своей страницы нет. */
    private static final Map<NoteType, String> FOLDERS = Map.of(
            NoteType.EVENT, "sobytiya", NoteType.CHARACTER, "personazhi", NoteType.CLAN, "rody",
            NoteType.RACE, "rasy", NoteType.PLACE, "mesta", NoteType.EPOCH, "epokhi",
            NoteType.SESSION, "sessii", NoteType.CREATION, "tvorchestvo");

    private static final Map<NoteType, String> TYPE_LABELS = Map.of(
            NoteType.EVENT, "Событие", NoteType.CHARACTER, "Персонаж", NoteType.CLAN, "Род",
            NoteType.RACE, "Раса", NoteType.PLACE, "Место", NoteType.EPOCH, "Эпоха",
            NoteType.SESSION, "Сессия", NoteType.CREATION, "Творчество", NoteType.NOW, "Сейчас");

    /**
     * Меню: пять пунктов, два из них — группы со списком. Внутри группы: файл → подпись.
     * Одиночный пункт — группа из одного файла (тогда он рисуется простой ссылкой).
     */
    private static final List<Map.Entry<String, Map<String, String>>> MENU = List.of(
            Map.entry("Главная", linked("index.html", "Главная")),
            Map.entry("Летопись", linked(
                    "hronologiya.html", "Хронология",
                    "liniya.html", "Линия времени",
                    "sessii.html", "Сессии",
                    "apokrify.html", "Слухи и апокрифы")),
            Map.entry("Мир", linked(
                    "personazhi.html", "Персонажи",
                    "rody-i-rasy.html", "Роды и расы",
                    "mesta.html", "Места",
                    "epokhi.html", "Эпохи")),
            Map.entry("Творчество", linked("tvorchestvo.html", "Творчество")),
            Map.entry("Предложить запись", linked("predlozhit.html", "Предложить запись")));

    /** Страница заметки подсвечивает в меню свой раздел: personazhi/x.html → «Мир». */
    private static final Map<String, String> FOLDER_TO_MENU = Map.of(
            "sobytiya", "hronologiya.html", "personazhi", "personazhi.html", "rody", "rody-i-rasy.html",
            "rasy", "rody-i-rasy.html", "mesta", "mesta.html", "epokhi", "epokhi.html",
            "sessii", "sessii.html", "tvorchestvo", "tvorchestvo.html");

    private final Vault vault;
    private final Path out;
    private final boolean reportHiddenLinks;
    /** Адрес сервера заявок (без «/» в конце) или {@code null}, если сервер ещё не подключён. */
    private final String serverUrl;
    private final MarkdownRenderer markdown = new MarkdownRenderer();
    private final TemplateEngine templates = createTemplateEngine();
    /** Заметка → адрес страницы от корня сайта. IdentityHashMap: сравниваем сами объекты, а не их поля. */
    private final Map<Note, String> urls = new IdentityHashMap<>();
    private int pageCount;

    /**
     * @param reportHiddenLinks предупреждать о ссылках на скрытые заметки. В GitHub Actions выключено:
     *                          журнал сборки публичный, а предупреждение выдаёт, что такая тайна существует
     */
    public SiteGenerator(Vault vault, Path out, boolean reportHiddenLinks) {
        this(vault, out, reportHiddenLinks, null);
    }

    /**
     * @param serverUrl адрес сервера заявок, например {@code https://eretreya.onrender.com};
     *                  {@code null} — форма «Предложить запись» покажет, что приём заявок ещё не открыт
     */
    public SiteGenerator(Vault vault, Path out, boolean reportHiddenLinks, String serverUrl) {
        this.vault = vault;
        this.out = out;
        this.reportHiddenLinks = reportHiddenLinks;
        this.serverUrl = serverUrl == null || serverUrl.isBlank() ? null : serverUrl.strip().replaceAll("/+$", "");
    }

    /** @return сколько HTML-страниц записано */
    public int generate() throws IOException {
        prepareOutput();
        assignUrls();
        copyAssets();

        renderIndex();
        renderChronology();
        renderTimeline();
        for (Note note : vault.notes()) {
            if (urls.containsKey(note)) {
                renderNote(note);
            }
        }
        renderCharacters();
        renderClansAndRaces();
        renderPlaces();
        renderEpochs();
        renderSessions();
        renderCreations();
        renderApocrypha();
        renderPropose();
        render("mine", "moi-zayavki.html", "Мои заявки", Map.of());
        return pageCount;
    }

    // =====================================================================
    // Подготовка
    // =====================================================================

    /** Очищаем папку сайта, но только если это точно наш прошлый сайт (есть метка) или она пуста. */
    private void prepareOutput() throws IOException {
        if (Files.exists(out)) {
            boolean empty;
            try (Stream<Path> list = Files.list(out)) {
                empty = list.findAny().isEmpty();
            }
            if (!empty && !Files.exists(out.resolve(MARKER))) {
                throw new IOException("Папка " + out.toAbsolutePath()
                        + " не пустая и не похожа на собранный сайт — не трогаю её. Укажи другую папку.");
            }
            try (Stream<Path> walk = Files.walk(out)) {
                for (Path p : walk.sorted(Comparator.reverseOrder()).toList()) {
                    Files.delete(p);
                }
            }
        }
        Files.createDirectories(out);
        Files.writeString(out.resolve(MARKER), "Папка собрана генератором летописи и перезаписывается при каждой сборке.\n");
        // Без этого файла GitHub Pages прогоняет сайт через Jekyll и прячет файлы на «_»
        Files.writeString(out.resolve(".nojekyll"), "");
    }

    private void assignUrls() {
        Map<String, Set<String>> used = new LinkedHashMap<>();
        for (Note note : vault.notes()) {
            String folder = FOLDERS.get(note.info().type());
            if (folder == null) {
                continue;
            }
            Set<String> taken = used.computeIfAbsent(folder, f -> new HashSet<>());
            String base = Slugs.slug(note.name());
            String slug = base;
            for (int i = 2; !taken.add(slug); i++) {
                slug = base + "-" + i;
            }
            urls.put(note, folder + "/" + slug + ".html");
        }
    }

    private void copyAssets() throws IOException {
        Files.createDirectories(out.resolve("assets"));
        for (String asset : ASSETS) {
            try (InputStream in = getClass().getResourceAsStream("/assets/" + asset)) {
                Files.copy(Objects.requireNonNull(in, asset), out.resolve("assets").resolve(asset));
            }
        }
        // D3 лежит в WebJars (обычные Maven-зависимости): путь внутри jar содержит версию,
        // её читаем из pom.properties того же jar, чтобы не прописывать версии второй раз
        StringBuilder d3 = new StringBuilder();
        for (String module : D3_MODULES) {
            String path = "/META-INF/resources/webjars/" + module + "/" + webjarVersion(module) + "/dist/" + module + ".min.js";
            try (InputStream in = getClass().getResourceAsStream(path)) {
                d3.append(new String(Objects.requireNonNull(in, path).readAllBytes(), StandardCharsets.UTF_8)).append('\n');
            }
        }
        Files.writeString(out.resolve("assets/d3-zoom.min.js"), d3, StandardCharsets.UTF_8);

        // Шрифты: woff2 для кириллицы и латиницы + текст лицензии OFL (её требуется класть рядом со шрифтом)
        Path fonts = Files.createDirectories(out.resolve("assets/fonts"));
        for (var font : FONTS.entrySet()) {
            String base = "/META-INF/resources/webjars/" + font.getKey() + "/" + webjarVersion(font.getKey()) + "/";
            for (String pattern : font.getValue()) {
                for (String subset : List.of("cyrillic", "latin")) {
                    String file = pattern.formatted(subset) + ".woff2";
                    copyResource(base + "files/" + file, fonts.resolve(file));
                }
            }
            copyResource(base + "LICENSE", fonts.resolve("LICENSE-" + font.getKey().replace("fontsource__", "") + ".txt"));
        }
    }

    /** Версия WebJar из его pom.properties — чтобы не прописывать её второй раз в коде. */
    private String webjarVersion(String artifact) throws IOException {
        java.util.Properties pom = new java.util.Properties();
        try (InputStream in = getClass().getResourceAsStream("/META-INF/maven/org.webjars.npm/" + artifact + "/pom.properties")) {
            pom.load(Objects.requireNonNull(in, artifact + ": нет WebJar в зависимостях"));
        }
        return pom.getProperty("version");
    }

    private void copyResource(String path, Path target) throws IOException {
        try (InputStream in = getClass().getResourceAsStream(path)) {
            Files.copy(Objects.requireNonNull(in, path), target);
        }
    }

    // =====================================================================
    // Ссылки
    // =====================================================================

    /** Ссылка на заметку со страницы, которая лежит на глубине {@code root} («» или «../»). */
    private LinkView link(Note note, String root) {
        String url = urls.get(note);
        return url == null ? LinkView.text(note.name()) : new LinkView(note.name(), root + url, false);
    }

    /** Вики-ссылка из заметки {@code from}: активная, если заметка есть, иначе неактивная. */
    private LinkView link(WikiLink wiki, String root, Note from) {
        var target = vault.resolve(wiki);
        if (target.isPresent()) {
            String url = urls.get(target.get());
            return url == null ? LinkView.text(wiki.text()) : new LinkView(wiki.text(), root + url, false);
        }
        if (reportHiddenLinks && vault.isHidden(wiki)) {
            vault.warn(new BuildWarning(from.info().file(), "ссылка [[" + wiki.target()
                    + "]] ведёт на скрытую заметку: имя видно на сайте, но ссылка не кликается"));
        }
        return new LinkView(wiki.text(), null, true);
    }

    private List<LinkView> links(Collection<WikiLink> wikis, String root, Note from) {
        return wikis.stream().map(w -> link(w, root, from)).toList();
    }

    /** Имя, под которым заметка показывается в фильтрах: настоящее имя, если ссылка найдена. */
    private String displayName(WikiLink wiki) {
        return vault.resolve(wiki).map(Note::name).orElse(wiki.target());
    }

    private boolean pointsTo(WikiLink wiki, Note note) {
        return vault.pointsTo(wiki, note);
    }

    private boolean anyPointsTo(Collection<WikiLink> wikis, Note note) {
        return wikis.stream().anyMatch(w -> pointsTo(w, note));
    }

    // =====================================================================
    // Главная и хронология
    // =====================================================================

    /** Линия времени: страница с данными внутри и те же данные отдельным файлом timeline.json. */
    private void renderTimeline() throws IOException {
        Integer now = vault.now().map(Note.Now::year).orElse(null);
        Map<String, Object> data = new TimelineBuilder(vault, n -> Optional.ofNullable(urls.get(n))).build(now);
        String json = Json.write(data);
        Files.writeString(out.resolve("timeline.json"), json, StandardCharsets.UTF_8);
        // Данные встраиваем и в саму страницу: fetch("timeline.json") не работает, если открыть сайт с диска
        render("timeline", "liniya.html", "Линия времени", Map.of("timelineJson", json));
    }

    /** Форма для игроков. Эпохи — из хранилища, чтобы игрок выбирал из настоящих, а не выдумывал. */
    private void renderPropose() throws IOException {
        List<String> epochs = vault.all(Note.Epoch.class).stream()
                .filter(Note::canon)
                .sorted(Comparator.comparing(Note.Epoch::order, Comparator.nullsLast(Comparator.naturalOrder())))
                .map(Note::name)
                .toList();
        render("propose", "predlozhit.html", "Предложить запись", Map.of("epochs", epochs));
    }

    private void renderIndex() throws IOException {
        List<Note.Event> events = canonEvents(e -> e.year() != null);
        Note.Now now = vault.now().orElse(null);

        // Текущая эпоха: из «Сейчас», иначе последняя эпоха без конца
        Note.Epoch epoch = now != null && now.epoch() != null
                ? vault.resolve(now.epoch()).filter(Note.Epoch.class::isInstance).map(Note.Epoch.class::cast).orElse(null)
                : vault.all(Note.Epoch.class).stream().filter(e -> e.end() == null)
                        .max(Comparator.comparing(Note.Epoch::order, Comparator.nullsFirst(Comparator.naturalOrder())))
                        .orElse(null);
        Integer year = now != null && now.year() != null ? now.year()
                : events.isEmpty() ? null : events.getLast().year();

        String nowHtml = now != null ? markdown.render(now.info().body(), w -> link(w, "", now)) : "";
        List<Item> latest = events.reversed().stream().limit(5).map(e -> item(e, "")).toList();
        render("index", "index.html", "Вековая летопись Эретреи",
                Map.of("page", new IndexPage(epoch == null ? null : link(epoch, ""), year, nowHtml, latest)));
    }

    private void renderChronology() throws IOException {
        String root = "";
        List<Note.Event> events = canonEvents(e -> true);

        // Эпоха → события. Эпохи по порядку, неизвестные эпохи в конце.
        Map<Note, List<Note.Event>> byEpoch = new LinkedHashMap<>();
        List<Note.Event> noEpoch = new ArrayList<>();
        for (Note.Event e : events) {
            vault.resolve(e.epoch()).filter(Note.Epoch.class::isInstance)
                    .ifPresentOrElse(ep -> byEpoch.computeIfAbsent(ep, k -> new ArrayList<>()).add(e), () -> noEpoch.add(e));
        }
        List<EpochGroup> groups = new ArrayList<>();
        byEpoch.keySet().stream()
                .map(Note.Epoch.class::cast)
                .sorted(Comparator.comparing(Note.Epoch::order, Comparator.nullsLast(Comparator.naturalOrder())))
                .forEach(ep -> groups.add(new EpochGroup(link(ep, root), span(ep), byYear(byEpoch.get(ep), root))));
        if (!noEpoch.isEmpty()) {
            groups.add(new EpochGroup(LinkView.text("Эпоха не указана"), "", byYear(noEpoch, root)));
        }

        List<Filter> filters = List.of(
                filter("epoch", "Эпоха", events, e -> List.of(displayName(e.epoch()))),
                filter("place", "Место", events, e -> e.place() == null ? List.of() : List.of(displayName(e.place()))),
                filter("person", "Персонаж", events, e -> e.participants().stream().map(this::displayName).toList()),
                filter("clan", "Род", events, e -> e.clans().stream().map(this::displayName).toList()),
                new Filter("importance", "Важность", Stream.of(Importance.values()).map(Importance::key).toList()));
        render("chronology", "hronologiya.html", "Хронология",
                Map.of("page", new ChronologyPage(groups, filters.stream().filter(f -> !f.options().isEmpty()).toList(), events.size())));
    }

    private List<YearGroup> byYear(List<Note.Event> events, String root) {
        Map<Integer, List<Item>> years = new LinkedHashMap<>(); // события уже отсортированы
        for (Note.Event e : events) {
            years.computeIfAbsent(e.year(), y -> new ArrayList<>()).add(item(e, root));
        }
        List<YearGroup> result = new ArrayList<>();
        years.forEach((y, items) -> result.add(new YearGroup(y == null ? "Год неизвестен" : "Год " + y, items)));
        return result;
    }

    private Filter filter(String key, String label, List<Note.Event> events, Function<Note.Event, List<String>> values) {
        Set<String> options = new TreeSet<>(Chronology.RUSSIAN);
        events.forEach(e -> options.addAll(values.apply(e)));
        return new Filter(key, label, List.copyOf(options));
    }

    // =====================================================================
    // Страница заметки
    // =====================================================================

    private void renderNote(Note note) throws IOException {
        String root = "../";
        List<Fact> facts = new ArrayList<>();
        List<Section> sections = new ArrayList<>();

        switch (note) {
            case Note.Event e -> {
                fact(facts, "Когда", LinkView.text(when(e)));
                fact(facts, "Эпоха", e.epoch() == null ? null : link(e.epoch(), root, e));
                fact(facts, "Место", e.place() == null ? null : link(e.place(), root, e));
                facts(facts, "Участники", links(e.participants(), root, e));
                facts(facts, "Роды", links(e.clans(), root, e));
                fact(facts, "Сессия", e.session() == null ? null : link(e.session(), root, e));
                fact(facts, "Мастер", text(e.master()));
                facts(facts, "Игроки", e.players().stream().map(LinkView::text).toList());
                fact(facts, "Важность", LinkView.text(e.importance().key()));
            }
            case Note.Character c -> {
                fact(facts, "Раса", c.race() == null ? null : link(c.race(), root, c));
                fact(facts, "Род", c.clan() == null ? null : link(c.clan(), root, c));
                fact(facts, "Эпоха", c.epoch() == null ? null : link(c.epoch(), root, c));
                fact(facts, "Сфера", text(c.sphere()));
                fact(facts, "Появился", c.appeared() == null ? null : LinkView.text("в " + c.appeared() + " году"));
                fact(facts, "Ушёл", c.departed() == null ? null : LinkView.text("в " + c.departed() + " году"));
                fact(facts, "Кто играет", text(playedBy(c)));
                sections.add(section("События", canonEvents(e -> anyPointsTo(e.participants(), c)), root));
                sections.add(section("Сессии", canon(Note.Session.class, s -> anyPointsTo(s.characters(), c)), root));
                sections.add(section("Творчество от лица персонажа", canon(Note.Creation.class, cr -> pointsTo(cr.voice(), c)), root));
            }
            case Note.Clan cl -> {
                fact(facts, "Раса", cl.race() == null ? null : link(cl.race(), root, cl));
                fact(facts, "Основан", cl.founded() == null ? null : LinkView.text("в " + cl.founded() + " году"));
                fact(facts, "Угас", LinkView.text(cl.extinct() == null ? "род жив" : "в " + cl.extinct() + " году"));
                fact(facts, "Основатель", cl.founder() == null ? null : link(cl.founder(), root, cl));
                fact(facts, "Ветвь рода", cl.branchOf() == null ? null : link(cl.branchOf(), root, cl));
                sections.add(section("Персонажи рода", canon(Note.Character.class, c -> pointsTo(c.clan(), cl)), root));
                sections.add(new Section("Связи с другими родами", relations(cl, root)));
                sections.add(section("Ветви рода", canon(Note.Clan.class, o -> pointsTo(o.branchOf(), cl)), root));
                sections.add(section("События", canonEvents(e -> anyPointsTo(e.clans(), cl)), root));
            }
            case Note.Race r -> {
                fact(facts, "Появились", r.appeared() == null ? null : LinkView.text("в " + r.appeared() + " году"));
                fact(facts, "Создатель", r.creator() == null ? null : link(r.creator(), root, r));
                fact(facts, "Родина", r.homeland() == null ? null : link(r.homeland(), root, r));
                sections.add(section("Роды", canon(Note.Clan.class, c -> pointsTo(c.race(), r)), root));
                sections.add(section("Персонажи", canon(Note.Character.class, c -> pointsTo(c.race(), r)), root));
            }
            case Note.Place p -> {
                fact(facts, "Вид", text(p.kind()));
                fact(facts, "Входит в", p.partOf() == null ? null : link(p.partOf(), root, p));
                fact(facts, "Появилось", p.appeared() == null ? null : LinkView.text("в " + p.appeared() + " году"));
                Set<Note> inside = placesInside(p);
                sections.add(section("Что здесь происходило",
                        canonEvents(e -> vault.resolve(e.place()).map(pl -> pl == p || inside.contains(pl)).orElse(false)), root));
                sections.add(section("Места внутри", canon(Note.Place.class, o -> pointsTo(o.partOf(), p)), root));
            }
            case Note.Epoch ep -> {
                fact(facts, "Годы", LinkView.text(span(ep)));
                sections.add(section("События эпохи", canonEvents(e -> pointsTo(e.epoch(), ep)), root));
            }
            case Note.Session s -> {
                fact(facts, "Дата игры", text(s.date()));
                fact(facts, "Мастер", text(s.master()));
                facts(facts, "Игроки", s.players().stream().map(LinkView::text).toList());
                facts(facts, "Персонажи", links(s.characters(), root, s));
                fact(facts, "Эпоха", s.epoch() == null ? null : link(s.epoch(), root, s));
                fact(facts, "Год в мире", s.year() == null ? null : LinkView.text(s.year().toString()));
                sections.add(section("События сессии", canonEvents(e -> pointsTo(e.session(), s)), root));
            }
            case Note.Creation cr -> {
                fact(facts, "Вид", cr.kind() == null ? null : LinkView.text(cr.kind().key()));
                fact(facts, "Автор", text(cr.author()));
                fact(facts, "От лица", cr.voice() == null ? null : link(cr.voice(), root, cr));
                fact(facts, "Роман", cr.novel() == null ? null : link(cr.novel(), root, cr));
                fact(facts, "Глава", cr.chapter() == null ? null : LinkView.text(cr.chapter().toString()));
                fact(facts, "Эпоха", cr.epoch() == null ? null : link(cr.epoch(), root, cr));
                fact(facts, "Год в мире", cr.year() == null ? null : LinkView.text(cr.year().toString()));
                List<Note.Creation> chapters = new ArrayList<>(canon(Note.Creation.class, o -> pointsTo(o.novel(), cr)));
                chapters.sort(Comparator.comparing(Note.Creation::chapter, Comparator.nullsLast(Comparator.naturalOrder())));
                sections.add(section("Главы", chapters, root));
            }
            case Note.Now n -> throw new IllegalStateException("У «Сейчас» нет своей страницы");
        }

        String body = markdown.render(note.info().body(), w -> link(w, root, note));
        NotePage page = new NotePage(note.name(), TYPE_LABELS.get(note.info().type()), !note.canon(), facts, body,
                sections.stream().filter(s -> !s.items().isEmpty()).toList());
        render("note", urls.get(note), note.name(), Map.of("page", page));
    }

    /** Связи рода: свои и те, что описаны у других родов. Повторы убираем. */
    private List<Item> relations(Note.Clan clan, String root) {
        List<Item> items = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        for (Note.Relation r : clan.relations()) {
            addRelation(items, seen, r, link(r.clan(), root, clan), clan);
        }
        for (Note.Clan other : vault.all(Note.Clan.class)) {
            for (Note.Relation r : other.relations()) {
                if (other != clan && pointsTo(r.clan(), clan)) {
                    addRelation(items, seen, r, link(other, root), other);
                }
            }
        }
        return items;
    }

    private void addRelation(List<Item> items, Set<String> seen, Note.Relation r, LinkView with, Note from) {
        if (seen.add(with.text() + "|" + r.kind() + "|" + r.from())) {
            String years = (r.from() == null ? "?" : r.from()) + "–" + (r.to() == null ? "сейчас" : r.to());
            String meta = r.kind().key() + ", " + years
                    + (r.event() == null ? "" : " · " + displayName(r.event()));
            items.add(new Item(with, meta, null, false, null, null));
        }
    }

    /** Все места, которые (через «входит_в») лежат внутри {@code place}, на любой глубине. */
    private Set<Note> placesInside(Note.Place place) {
        Set<Note> result = java.util.Collections.newSetFromMap(new IdentityHashMap<>());
        List<Note> queue = new ArrayList<>(List.of(place));
        while (!queue.isEmpty()) {
            Note current = queue.removeLast();
            for (Note.Place p : vault.all(Note.Place.class)) {
                // result.add вернёт false, если место уже встречалось — так не зациклимся на «A в B, B в A»
                if (pointsTo(p.partOf(), current) && p != place && result.add(p)) {
                    queue.add(p);
                }
            }
        }
        return result;
    }

    // =====================================================================
    // Перечни
    // =====================================================================

    private void renderCharacters() throws IOException {
        Map<String, List<Item>> byRace = new java.util.TreeMap<>(Chronology.RUSSIAN);
        for (Note.Character c : sortedByName(canon(Note.Character.class, c -> true))) {
            String race = c.race() == null ? "Без расы" : displayName(c.race());
            byRace.computeIfAbsent(race, k -> new ArrayList<>()).add(item(c, ""));
        }
        renderList("personazhi.html", "Персонажи", "Все, кто оставил след в летописи. Сгруппированы по расам.",
                groups(byRace));
    }

    private void renderClansAndRaces() throws IOException {
        renderList("rody-i-rasy.html", "Роды и расы", null, List.of(
                new Section("Расы", items(sortedByName(canon(Note.Race.class, r -> true)))),
                new Section("Роды", items(sortedByName(canon(Note.Clan.class, c -> true))))));
    }

    private void renderPlaces() throws IOException {
        renderList("mesta.html", "Места", null,
                List.of(new Section("", items(sortedByName(canon(Note.Place.class, p -> true))))));
    }

    private void renderEpochs() throws IOException {
        List<Note.Epoch> epochs = new ArrayList<>(canon(Note.Epoch.class, e -> true));
        epochs.sort(Comparator.comparing(Note.Epoch::order, Comparator.nullsLast(Comparator.naturalOrder())));
        renderList("epokhi.html", "Эпохи", null, List.of(new Section("", items(epochs))));
    }

    private void renderSessions() throws IOException {
        List<Note.Session> sessions = new ArrayList<>(canon(Note.Session.class, s -> true));
        // Свежие игры сверху; дата в формате ГГГГ-ММ-ДД сортируется как обычная строка
        sessions.sort(Comparator.comparing(Note.Session::date, Comparator.nullsLast(Comparator.reverseOrder())));
        renderList("sessii.html", "Сессии", "Отчёты об играх, из которых выросли записи летописи.",
                List.of(new Section("", items(sessions))));
    }

    private void renderCreations() throws IOException {
        Map<CreationKind, List<Item>> byKind = new java.util.EnumMap<>(CreationKind.class);
        List<Note.Creation> creations = sortedByName(canon(Note.Creation.class, c -> c.kind() != null));
        Set<String> kinds = new TreeSet<>(Chronology.RUSSIAN);
        Set<String> authors = new TreeSet<>(Chronology.RUSSIAN);
        for (Note.Creation c : creations) {
            kinds.add(c.kind().key());
            if (c.author() != null) {
                authors.add(c.author());
            }
            String filters = Json.write(Map.of("kind", List.of(c.kind().key()),
                    "author", c.author() == null ? List.of() : List.of(c.author())));
            Item base = item(c, "");
            byKind.computeIfAbsent(c.kind(), k -> new ArrayList<>())
                    .add(new Item(base.link(), base.meta(), base.summary(), false, filters, searchText(c.name(), c.info().summary(), c.author())));
        }
        Map<String, List<Item>> titled = new LinkedHashMap<>();
        byKind.forEach((kind, items) -> titled.put(switch (kind) {
            case POEM -> "Стихи";
            case STORY -> "Рассказы";
            case NOVEL -> "Романы";
        }, items));
        ListPage page = new ListPage("Творчество", "Стихи, рассказы и романы об Эретрее.",
                List.of(new Filter("kind", "Вид", List.copyOf(kinds)), new Filter("author", "Автор", List.copyOf(authors))),
                true, groups(titled));
        render("list", "tvorchestvo.html", page.title(), Map.of("page", page));
    }

    private void renderApocrypha() throws IOException {
        Map<String, List<Item>> byType = new LinkedHashMap<>();
        for (NoteType type : NoteType.values()) {
            List<Note> notes = vault.notes().stream()
                    .filter(n -> !n.canon() && n.info().type() == type && urls.containsKey(n))
                    .sorted(Comparator.comparing(Note::name, Chronology.RUSSIAN))
                    .toList();
            if (!notes.isEmpty()) {
                byType.put(TYPE_LABELS.get(type), items(notes));
            }
        }
        renderList("apokrify.html", "Слухи и апокрифы",
                "То, что рассказывают у костра, но чего, возможно, никогда не было. Это не канон летописи.",
                groups(byType));
    }

    private void renderList(String file, String title, String intro, List<Section> groups) throws IOException {
        render("list", file, title, Map.of("page", new ListPage(title, intro, List.of(), false, groups)));
    }

    // =====================================================================
    // Элементы списков
    // =====================================================================

    private Item item(Note note, String root) {
        String meta = switch (note) {
            case Note.Event e -> when(e);
            case Note.Character c -> join(c.race() == null ? null : displayName(c.race()), c.sphere());
            case Note.Clan c -> c.founded() == null ? null : "основан в " + c.founded() + " году";
            case Note.Race r -> r.appeared() == null ? null : "появились в " + r.appeared() + " году";
            case Note.Place p -> join(p.kind(), p.partOf() == null ? null : "в: " + displayName(p.partOf()));
            case Note.Epoch e -> span(e);
            case Note.Session s -> s.date();
            case Note.Creation c -> join(c.kind() == null ? null : c.kind().key(), c.author(),
                    c.novel() == null ? null : "глава " + Objects.requireNonNullElse(c.chapter(), "?") + " романа «" + displayName(c.novel()) + "»");
            case Note.Now n -> null;
        };
        if (note instanceof Note.Event e) {
            String filters = Json.write(Map.of(
                    "epoch", e.epoch() == null ? List.of() : List.of(displayName(e.epoch())),
                    "place", e.place() == null ? List.of() : List.of(displayName(e.place())),
                    "person", e.participants().stream().map(this::displayName).toList(),
                    "clan", e.clans().stream().map(this::displayName).toList(),
                    "importance", List.of(e.importance().key())));
            String search = searchText(Stream.concat(
                    Stream.of(e.name(), e.info().summary(), e.place() == null ? null : displayName(e.place())),
                    e.participants().stream().map(this::displayName)).toArray(String[]::new));
            return new Item(link(e, root), meta, e.info().summary(), e.importance() == Importance.GREAT, filters, search);
        }
        return new Item(link(note, root), meta, note.info().summary(), false, null, null);
    }

    private List<Item> items(List<? extends Note> notes) {
        return notes.stream().map(n -> item(n, "")).toList();
    }

    private Section section(String title, List<? extends Note> notes, String root) {
        return new Section(title, notes.stream().map(n -> item(n, root)).toList());
    }

    private static List<Section> groups(Map<String, List<Item>> map) {
        List<Section> result = new ArrayList<>();
        map.forEach((title, items) -> {
            if (!items.isEmpty()) {
                result.add(new Section(title, items));
            }
        });
        return result;
    }

    // =====================================================================
    // Выборки
    // =====================================================================

    /** Канонические события, по порядку летописи. Апокрифы в ленту не попадают — у них свой раздел. */
    private List<Note.Event> canonEvents(Predicate<Note.Event> filter) {
        return vault.all(Note.Event.class).stream().filter(Note::canon).filter(filter)
                .sorted(Chronology.BY_TIME).toList();
    }

    private <T extends Note> List<T> canon(Class<T> type, Predicate<T> filter) {
        return vault.all(type).stream().filter(Note::canon).filter(filter).toList();
    }

    private static <T extends Note> List<T> sortedByName(List<T> notes) {
        return notes.stream().sorted(Comparator.comparing(Note::name, Chronology.RUSSIAN)).toList();
    }

    // =====================================================================
    // Тексты
    // =====================================================================

    static String when(Note.Event e) {
        if (e.year() == null) {
            return "год неизвестен";
        }
        String s = e.yearEnd() != null ? "Годы " + e.year() + "–" + e.yearEnd() : "Год " + e.year();
        return e.season() == null ? s : s + ", " + e.season().key();
    }

    private static String span(Note.Epoch e) {
        if (e.start() == null) {
            return "";
        }
        return "с " + e.start() + " года" + (e.end() == null ? " — идёт сейчас" : " по " + e.end() + " год");
    }

    private static String playedBy(Note.Character c) {
        if (c.playedBy() == null) {
            return null;
        }
        return c.playedBy() == PlayedBy.MASTER ? "мастер" : "игрок" + (c.player() == null ? "" : " " + c.player());
    }

    /** Текст для поиска: всё в нижнем регистре, «ё» → «е», чтобы «Сквознячок» находился и как «сквознячек». */
    private static String searchText(String... parts) {
        return String.join(" ", Stream.of(parts).filter(Objects::nonNull).toList())
                .toLowerCase(Locale.ROOT).replace('ё', 'е');
    }

    private static String join(String... parts) {
        String s = String.join(" · ", Stream.of(parts).filter(Objects::nonNull).toList());
        return s.isEmpty() ? null : s;
    }

    private static LinkView text(String s) {
        return s == null ? null : LinkView.text(s);
    }

    private static void fact(List<Fact> facts, String label, LinkView value) {
        if (value != null) {
            facts.add(new Fact(label, List.of(value)));
        }
    }

    private static void facts(List<Fact> facts, String label, List<LinkView> values) {
        if (!values.isEmpty()) {
            facts.add(new Fact(label, values));
        }
    }

    // =====================================================================
    // Вывод
    // =====================================================================

    private void render(String template, String file, String title, Map<String, Object> vars) throws IOException {
        String root = file.contains("/") ? "../" : "";
        Context ctx = new Context(Locale.of("ru"));
        ctx.setVariable("root", root);
        ctx.setVariable("title", title);
        ctx.setVariable("nav", nav(file, root));
        ctx.setVariable("serverUrl", serverUrl); // нужен в шапке на всех страницах: вход через GitHub
        vars.forEach(ctx::setVariable);
        Path target = out.resolve(file);
        Files.createDirectories(target.getParent());
        Files.writeString(target, templates.process(template, ctx), StandardCharsets.UTF_8);
        pageCount++;
    }

    private static List<Views.NavEntry> nav(String current, String root) {
        String page = current.contains("/")
                ? FOLDER_TO_MENU.getOrDefault(current.substring(0, current.indexOf('/')), "")
                : current;
        List<Views.NavEntry> result = new ArrayList<>();
        for (var group : MENU) {
            List<NavItem> items = group.getValue().entrySet().stream()
                    .map(e -> new NavItem(e.getValue(), root + e.getKey(), e.getKey().equals(page)))
                    .toList();
            boolean active = items.stream().anyMatch(NavItem::active);
            result.add(new Views.NavEntry(group.getKey(), items.size() == 1 ? items.getFirst().href() : null,
                    active, items.size() == 1 ? List.of() : items));
        }
        return result;
    }

    private static TemplateEngine createTemplateEngine() {
        ClassLoaderTemplateResolver resolver = new ClassLoaderTemplateResolver();
        resolver.setPrefix("templates/");
        resolver.setSuffix(".html");
        resolver.setTemplateMode(TemplateMode.HTML);
        resolver.setCharacterEncoding("UTF-8");
        TemplateEngine engine = new TemplateEngine();
        engine.setTemplateResolver(resolver);
        return engine;
    }

    private static Map<String, String> linked(String... pairs) {
        Map<String, String> map = new LinkedHashMap<>();
        for (int i = 0; i < pairs.length; i += 2) {
            map.put(pairs[i], pairs[i + 1]);
        }
        return map;
    }
}
