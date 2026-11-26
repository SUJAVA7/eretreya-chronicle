package io.github.sujava7.eretreya.core;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class VaultReaderTest {

    @TempDir
    Path vault;

    private void write(String path, String text) throws IOException {
        Path file = vault.resolve(path);
        Files.createDirectories(file.getParent());
        Files.writeString(file, text);
    }

    @Test
    void читаетОткрытыеПропускаетСлужебныеИЗапоминаетСкрытые() throws IOException {
        write("Персонажи/Отец.md", """
                ---
                тип: персонаж
                aliases: [Бог, Эру]
                раса:
                род:
                эпоха: "[[Эпоха Сотворения]]"
                играет: мастер
                канон: да
                скрыто: нет
                ---
                """);
        write("Персонажи/Тайна.md", "---\nтип: персонаж\nскрыто: да\n---\n");
        write("_Шаблоны/Событие.md", "---\nтип: событие\n---\n");
        write("_Как вести летопись.md", "без полей");
        write(".obsidian/заметка.md", "без полей");

        Vault v = VaultReader.read(vault);

        assertThat(v.notes()).extracting(Note::name).containsExactly("Отец");
        assertThat(v.warnings()).isEmpty();
        assertThat(v.resolve(WikiLink.of("бог"))).map(Note::name).contains("Отец");
        assertThat(v.resolve(WikiLink.of("Тайна"))).isEmpty();
        assertThat(v.isHidden(WikiLink.of("Тайна"))).isTrue();
        assertThat(v.isHidden(WikiLink.of("Ещё не написано"))).isFalse();
    }
}
