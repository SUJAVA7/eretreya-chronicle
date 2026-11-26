package io.github.sujava7.eretreya.generator;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.net.URISyntaxException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Stream;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import io.github.sujava7.eretreya.core.Note;
import io.github.sujava7.eretreya.core.Season;
import io.github.sujava7.eretreya.core.Vault;
import io.github.sujava7.eretreya.core.VaultReader;

/**
 * Проверки на демо-хранилище (src/test/resources/demo-vault): выдуманные эпохи, роды и связи,
 * чтобы было что показать на линии времени. Это не канон Эретреи.
 */
class DemoVaultTest {

    static Vault vault;
    @TempDir
    static Path site;

    @BeforeAll
    static void собрать() throws IOException, URISyntaxException {
        Path demo = Path.of(DemoVaultTest.class.getResource("/demo-vault").toURI());
        vault = VaultReader.read(demo);
        new SiteGenerator(vault, site, true).generate();
    }

    @Test
    void демоСобираетсяБезПредупреждений() {
        assertThat(vault.warnings()).isEmpty();
    }

    @Test
    void тайнаНеПопадаетНиВОдинФайл() throws IOException {
        try (Stream<Path> files = Files.walk(site)) {
            // Шрифты (.woff2) — двоичные файлы из WebJars, текст заметок туда попасть не может
            for (Path p : files.filter(Files::isRegularFile).filter(p -> !p.toString().endsWith(".woff2")).toList()) {
                assertThat(Files.readString(p, StandardCharsets.UTF_8))
                        .as(p.toString())
                        .doesNotContain("СЕКРЕТ_ДЕМО")
                        .doesNotContain("Тайна восьмого брата");
            }
        }
    }

    @Test
    void страницаЛинииИD3() throws IOException {
        assertThat(Files.readString(site.resolve("liniya.html"), StandardCharsets.UTF_8))
                .contains("id=\"timeline-data\"")
                .contains("assets/d3-zoom.min.js");
        assertThat(Files.readString(site.resolve("assets/d3-zoom.min.js"), StandardCharsets.UTF_8))
                .contains("d3-selection").contains("d3-zoom");
    }

    @Test
    void шрифтыЛицензииИСезоны() throws IOException {
        assertThat(site.resolve("assets/fonts/alegreya-cyrillic-400-normal.woff2")).exists();
        assertThat(site.resolve("assets/fonts/jetbrains-mono-cyrillic-400-normal.woff2")).exists();
        assertThat(site.resolve("assets/fonts/LICENSE-alegreya.txt")).content().contains("SIL Open Font License");
        // Каждый файл, на который ссылается fonts.css, должен лежать на сайте
        String fontsCss = Files.readString(site.resolve("assets/fonts.css"), StandardCharsets.UTF_8);
        var matcher = java.util.regex.Pattern.compile("url\\((fonts/[^)]+)\\)").matcher(fontsCss);
        int count = 0;
        while (matcher.find()) {
            assertThat(site.resolve("assets").resolve(matcher.group(1))).exists();
            count++;
        }
        assertThat(count).isEqualTo(14);
        assertThat(Files.readString(site.resolve("index.html"), StandardCharsets.UTF_8))
                .contains("data-season").contains("assets/seasons.css").contains("season-switch");
    }

    @Test
    @SuppressWarnings("unchecked")
    void данныеЛинии() {
        Map<String, Object> data = new TimelineBuilder(vault, n -> Optional.of("x.html")).build(260);
        var events = (List<Map<String, Object>>) data.get("events");
        var clans = (List<Map<String, Object>>) data.get("clans");
        var relations = (List<Map<String, Object>>) data.get("relations");

        assertThat(data.get("now")).isEqualTo(260);
        assertThat((List<?>) data.get("epochs")).hasSize(3);
        // Апокриф и скрытое событие на линию не попадают
        assertThat(events).extracting(e -> e.get("name"))
                .contains("Пробуждение Отца", "Война в Пепельных холмах")
                .doesNotContain("Слух о драконе", "Тайна восьмого брата");
        assertThat(events).filteredOn(e -> e.get("name").equals("Война в Пепельных холмах"))
                .singleElement().satisfies(e -> assertThat(e.get("yearEnd")).isEqualTo(245));
        // Род Пепла — ветвь рода Зари
        assertThat(clans).filteredOn(c -> c.get("name").equals("Род Пепла"))
                .singleElement().satisfies(c -> assertThat(c.get("parent")).isEqualTo("rod-zari"));
        assertThat(relations).hasSize(4);
    }

    @Test
    void сезонСдвигаетСобытиеВнутриГода() {
        var info = new Note.Info("x", "x.md", null, true, null, List.of(), "");
        var spring = new Note.Event(info, null, 14, null, Season.SPRING, null, null, List.of(), List.of(), null, null, List.of(), null);
        var winter = new Note.Event(info, null, 14, null, Season.WINTER, null, null, List.of(), List.of(), null, null, List.of(), null);
        var none = new Note.Event(info, null, 14, null, null, null, null, List.of(), List.of(), null, null, List.of(), null);

        assertThat(TimelineBuilder.position(none)).isEqualTo(14.0);
        assertThat(TimelineBuilder.position(spring)).isEqualTo(14.125);
        assertThat(TimelineBuilder.position(winter)).isEqualTo(14.875);
    }
}
