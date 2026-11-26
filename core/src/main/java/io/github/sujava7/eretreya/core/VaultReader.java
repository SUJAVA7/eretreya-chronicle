package io.github.sujava7.eretreya.core;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Stream;

/** Читает папку хранилища Obsidian целиком. */
public final class VaultReader {

    private VaultReader() {
    }

    /**
     * Обходит хранилище и разбирает все заметки.
     * Пропускаются файлы и папки, чьё имя начинается с «_» или «.» (шаблоны, памятки, настройки Obsidian).
     */
    public static Vault read(Path root) throws IOException {
        if (!Files.isDirectory(root)) {
            throw new IOException("Папка хранилища не найдена: " + root.toAbsolutePath());
        }
        List<Path> files;
        try (Stream<Path> walk = Files.walk(root)) {
            files = walk.filter(Files::isRegularFile)
                    .filter(p -> p.getFileName().toString().endsWith(".md"))
                    .filter(p -> !isSkipped(root.relativize(p)))
                    .sorted() // одинаковый порядок на любой машине — одинаковый сайт
                    .toList();
        } catch (UncheckedIOException e) {
            throw e.getCause();
        }

        List<BuildWarning> warnings = new ArrayList<>();
        List<Note> notes = new ArrayList<>();
        Set<String> hidden = new HashSet<>();
        for (Path path : files) {
            String rel = toVaultPath(root.relativize(path));
            String text;
            try {
                text = Files.readString(path, StandardCharsets.UTF_8);
            } catch (CharacterCodingException e) {
                warnings.add(new BuildWarning(rel, "файл не в кодировке UTF-8 — пересохрани его в Obsidian"));
                continue;
            }
            switch (NoteParser.parse(rel, text, warnings)) {
                case NoteParser.Result.Parsed(Note note) -> notes.add(note);
                case NoteParser.Result.Hidden(String name, List<String> aliases) -> {
                    hidden.add(Vault.key(name));
                    aliases.forEach(a -> hidden.add(Vault.key(a)));
                }
                case NoteParser.Result.Failed() -> { }
            }
        }
        return new Vault(notes, hidden, warnings);
    }

    private static boolean isSkipped(Path relative) {
        for (Path part : relative) {
            String s = part.toString();
            if (s.startsWith("_") || s.startsWith(".")) {
                return true;
            }
        }
        return false;
    }

    /** Путь с «/» на любой ОС: так он одинаково выглядит в предупреждениях на Windows и в Actions. */
    private static String toVaultPath(Path relative) {
        List<String> parts = new ArrayList<>();
        relative.forEach(p -> parts.add(p.toString()));
        return String.join("/", parts);
    }
}
