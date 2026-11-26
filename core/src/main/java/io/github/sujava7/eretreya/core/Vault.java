package io.github.sujava7.eretreya.core;

import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * Прочитанное хранилище: только открытые заметки, плюс имена скрытых.
 *
 * <p>Тексты скрытых заметок сюда не попадают вообще — значит, генератор физически не может
 * случайно вставить их на сайт. Имена скрытых нужны только чтобы отличать ссылку на тайну
 * от ссылки на ещё не написанную заметку.
 */
public final class Vault {

    private final List<Note> notes;
    private final Set<String> hiddenKeys;
    private final List<BuildWarning> warnings;
    /** Имя или псевдоним в нижнем регистре → заметка. */
    private final Map<String, Note> index = new HashMap<>();

    public Vault(List<Note> notes, Set<String> hiddenKeys, List<BuildWarning> warnings) {
        this.notes = List.copyOf(notes);
        this.hiddenKeys = Set.copyOf(hiddenKeys);
        this.warnings = warnings;

        // Сначала имена файлов, потом псевдонимы: имя всегда важнее чужого псевдонима
        for (Note note : this.notes) {
            Note previous = index.putIfAbsent(key(note.name()), note);
            if (previous != null) {
                warnings.add(new BuildWarning(note.info().file(),
                        "заметка с таким же именем уже есть: " + previous.info().file() + " — ссылки ведут на неё"));
            }
        }
        for (Note note : this.notes) {
            for (String alias : note.info().aliases()) {
                index.putIfAbsent(key(alias), note);
            }
        }
    }

    public List<Note> notes() {
        return notes;
    }

    /** Все открытые заметки одного вида, например {@code vault.all(Note.Event.class)}. */
    public <T extends Note> List<T> all(Class<T> type) {
        return notes.stream().filter(type::isInstance).map(type::cast).toList();
    }

    /** Найти заметку по ссылке. Пусто, если заметки нет или она скрыта. */
    public Optional<Note> resolve(WikiLink link) {
        return link == null ? Optional.empty() : Optional.ofNullable(index.get(key(link.target())));
    }

    /** Ведёт ли ссылка на скрытую заметку. */
    public boolean isHidden(WikiLink link) {
        return link != null && !index.containsKey(key(link.target())) && hiddenKeys.contains(key(link.target()));
    }

    /** Ссылка указывает именно на эту заметку? */
    public boolean pointsTo(WikiLink link, Note note) {
        return resolve(link).map(n -> n == note).orElse(false);
    }

    public Optional<Note.Now> now() {
        return all(Note.Now.class).stream().findFirst();
    }

    public List<BuildWarning> warnings() {
        return Collections.unmodifiableList(warnings);
    }

    /** Добавить предупреждение, найденное уже после чтения (например генератором). */
    public void warn(BuildWarning warning) {
        if (!warnings.contains(warning)) {
            warnings.add(warning);
        }
    }

    static String key(String name) {
        // Obsidian сравнивает имена без учёта регистра; «ё» и «е» мастера тоже часто путают
        return name.strip().toLowerCase(Locale.ROOT).replace('ё', 'е');
    }
}
