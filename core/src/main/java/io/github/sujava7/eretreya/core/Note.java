package io.github.sujava7.eretreya.core;

import java.util.List;

/**
 * Заметка хранилища, уже разобранная и проверенная.
 *
 * <p>Это <b>sealed</b>-интерфейс: все возможные виды заметок перечислены ниже как записи (record).
 * Благодаря этому {@code switch} по заметке компилятор проверяет на полноту: если добавить новый тип
 * и забыть его где-то обработать, код просто не соберётся.
 *
 * <p>Пустые необязательные поля хранятся как {@code null} (для чисел и ссылок) или пустой список.
 * Скрытые заметки ({@code скрыто: да}) сюда вообще не попадают — их отсеивает {@link NoteParser}.
 */
public sealed interface Note {

    Info info();

    default String name() {
        return info().name();
    }

    default boolean canon() {
        return info().canon();
    }

    /**
     * Общие поля всех заметок.
     *
     * @param name    имя заметки = имя файла без {@code .md}; по нему работают ссылки
     * @param file    путь относительно корня хранилища, для предупреждений
     * @param canon   {@code канон: да}
     * @param summary {@code кратко}, может быть {@code null}
     * @param aliases другие имена ({@code aliases})
     * @param body    текст заметки в Markdown (без полей)
     */
    record Info(String name, String file, NoteType type, boolean canon, String summary,
                List<String> aliases, String body) {
    }

    record Event(Info info, WikiLink epoch, Integer year, Integer yearEnd, Season season, Integer order,
                 WikiLink place, List<WikiLink> participants, List<WikiLink> clans, WikiLink session,
                 String master, List<String> players, Importance importance) implements Note {
    }

    record Character(Info info, WikiLink race, WikiLink clan, WikiLink epoch, Integer appeared,
                     Integer departed, String sphere, PlayedBy playedBy, String player,
                     boolean key) implements Note {
    }

    record Clan(Info info, WikiLink race, Integer founded, Integer extinct, WikiLink founder,
                WikiLink branchOf, List<Relation> relations, String color) implements Note {
    }

    /** Связь рода с другим родом (элемент списка {@code связи}). */
    record Relation(WikiLink clan, RelationKind kind, Integer from, Integer to, WikiLink event) {
    }

    record Race(Info info, Integer appeared, WikiLink creator, WikiLink homeland) implements Note {
    }

    record Place(Info info, String kind, WikiLink partOf, Integer appeared) implements Note {
    }

    record Epoch(Info info, Integer order, Integer start, Integer end, String style,
                 String color) implements Note {
    }

    record Session(Info info, String date, String master, List<String> players,
                   List<WikiLink> characters, WikiLink epoch, Integer year) implements Note {
    }

    record Creation(Info info, CreationKind kind, String author, WikiLink voice, WikiLink epoch,
                    Integer year, WikiLink novel, Integer chapter) implements Note {
    }

    /** Служебная заметка «Сейчас»: текущая эпоха и год. Своей страницы на сайте не имеет. */
    record Now(Info info, WikiLink epoch, Integer year) implements Note {
    }
}
