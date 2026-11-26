package io.github.sujava7.eretreya.core;

import java.util.Arrays;
import java.util.Optional;

/** Тип заметки (поле {@code тип}) и папка, в которой такие заметки обычно лежат. */
public enum NoteType {
    EVENT("событие", "Летопись"),
    CHARACTER("персонаж", "Персонажи"),
    CLAN("род", "Расы и роды"),
    RACE("раса", "Расы и роды"),
    PLACE("место", "Места"),
    EPOCH("эпоха", "Эпохи"),
    SESSION("сессия", "Сессии"),
    CREATION("творчество", "Творчество"),
    /** Служебная заметка «Сейчас.md» в корне хранилища. */
    NOW("сейчас", "");

    private final String key;
    private final String folder;

    NoteType(String key, String folder) {
        this.key = key;
        this.folder = folder;
    }

    public String key() {
        return key;
    }

    /** Папка верхнего уровня; пустая строка — корень хранилища. */
    public String folder() {
        return folder;
    }

    public static Optional<NoteType> fromKey(String key) {
        return Arrays.stream(values()).filter(t -> t.key.equalsIgnoreCase(key.strip())).findFirst();
    }
}
