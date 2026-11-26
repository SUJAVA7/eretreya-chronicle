package io.github.sujava7.eretreya.generator;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Stream;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import io.github.sujava7.eretreya.core.BuildWarning;
import io.github.sujava7.eretreya.core.Vault;
import io.github.sujava7.eretreya.core.VaultReader;

class SiteGeneratorTest {

    @TempDir
    Path vaultDir;
    @TempDir
    Path siteDir;

    private void write(String path, String text) throws IOException {
        Path file = vaultDir.resolve(path);
        Files.createDirectories(file.getParent());
        Files.writeString(file, text);
    }

    @BeforeEach
    void небольшоеХранилище() throws IOException {
        write("Эпохи/Эпоха Сотворения.md", """
                ---
                тип: эпоха
                порядок: 1
                начало: 0
                канон: да
                скрыто: нет
                ---
                """);
        write("Персонажи/Отец.md", """
                ---
                тип: персонаж
                раса:
                род:
                эпоха: "[[Эпоха Сотворения]]"
                играет: мастер
                канон: да
                скрыто: нет
                ---
                Создатель.
                """);
        write("Летопись/Пробуждение Отца.md", """
                ---
                тип: событие
                эпоха: "[[Эпоха Сотворения]]"
                год: 0
                участники: ["[[Отец]]", "[[Восьмой брат]]"]
                важность: великое
                канон: да
                скрыто: нет
                кратко: Точка осознала себя
                ---
                Свет. Позже явится [[Восьмой брат]] и [[Всеобщая библиотека]].
                """);
        write("Персонажи/Восьмой брат.md", """
                ---
                тип: персонаж
                скрыто: да
                ---
                СЕКРЕТНЫЙ_ТЕКСТ: восьмой брат предаст Отца в 70 году.
                """);
        write("Летопись/Слух о драконе.md", """
                ---
                тип: событие
                эпоха: "[[Эпоха Сотворения]]"
                год: 5
                важность: малое
                канон: нет
                скрыто: нет
                ---
                Говорят, видели дракона.
                """);
    }

    private Vault generate(boolean reportHiddenLinks) throws IOException {
        Vault vault = VaultReader.read(vaultDir);
        new SiteGenerator(vault, siteDir, reportHiddenLinks).generate();
        return vault;
    }

    private String page(String path) throws IOException {
        return Files.readString(siteDir.resolve(path), StandardCharsets.UTF_8);
    }

    private List<String> allFiles() throws IOException {
        try (Stream<Path> walk = Files.walk(siteDir)) {
            // Шрифты (.woff2) — двоичные файлы из WebJars, текст заметок туда попасть не может
            return walk.filter(Files::isRegularFile).filter(p -> !p.toString().endsWith(".woff2")).map(p -> {
                try {
                    return Files.readString(p, StandardCharsets.UTF_8);
                } catch (IOException e) {
                    throw new RuntimeException(e);
                }
            }).toList();
        }
    }

    @Test
    void текстСкрытойЗаметкиНеПопадаетНиВОдинФайл() throws IOException {
        generate(false);

        assertThat(allFiles()).noneMatch(text -> text.contains("СЕКРЕТНЫЙ_ТЕКСТ"));
        assertThat(siteDir.resolve("personazhi/vosmoy-brat.html")).doesNotExist();
    }

    @Test
    void страницыЗаметокИРазделов() throws IOException {
        generate(false);

        assertThat(siteDir.resolve("index.html")).exists();
        assertThat(siteDir.resolve(".nojekyll")).exists();
        assertThat(siteDir.resolve("assets/style.css")).exists();
        assertThat(page("sobytiya/probuzhdenie-ottsa.html"))
                .contains("<h1>Пробуждение Отца</h1>")
                .contains("href=\"../personazhi/otets.html\"")
                .contains("<span class=\"link-missing\" title=\"Эта запись ещё не написана\">Всеобщая библиотека</span>");
        // На странице персонажа автоматически собраны события, где он участвовал
        assertThat(page("personazhi/otets.html")).contains("href=\"../sobytiya/probuzhdenie-ottsa.html\"");
    }

    @Test
    void апокрифОтдельноОтЛенты() throws IOException {
        generate(false);

        assertThat(page("hronologiya.html"))
                .contains("Пробуждение Отца")
                .doesNotContain("Слух о драконе");
        assertThat(page("apokrify.html")).contains("Слух о драконе");
        assertThat(page("sobytiya/slukh-o-drakone.html")).contains("apocrypha-badge");
    }

    @Test
    void предупреждениеОСсылкеНаТайнуТолькоЛокально() throws IOException {
        assertThat(generate(true).warnings()).extracting(BuildWarning::message)
                .anyMatch(m -> m.contains("[[Восьмой брат]]"));
        assertThat(generate(false).warnings()).extracting(BuildWarning::message)
                .noneMatch(m -> m.contains("Восьмой брат"));
    }

    @Test
    void чужуюНепустуюПапкуНеОчищает() throws IOException {
        Files.writeString(siteDir.resolve("важный файл.txt"), "не удалять");

        assertThatThrownBy(() -> generate(false)).isInstanceOf(IOException.class);
        assertThat(siteDir.resolve("важный файл.txt")).exists();
    }
}
