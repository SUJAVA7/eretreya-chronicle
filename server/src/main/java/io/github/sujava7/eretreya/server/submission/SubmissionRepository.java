package io.github.sujava7.eretreya.server.submission;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import io.github.sujava7.eretreya.server.submission.Submission.Status;
import io.github.sujava7.eretreya.server.submission.Submission.Story;

/**
 * Работа с таблицей {@code submission}. SQL пишем сами, JdbcClient только выполняет его.
 *
 * <p>Параметры всегда передаются через {@code :имя}, а не склейкой строк: так драйвер сам
 * экранирует значения, и SQL-инъекция из текста игрока невозможна.
 */
@Repository
public class SubmissionRepository {

    private static final String COLUMNS = """
            id, status, player_name, author_provider, author_login,
            title, character_name, epoch, world_year, what_happened, contemporaries,
            edited_title, edited_character_name, edited_epoch, edited_world_year,
            edited_what_happened, edited_contemporaries,
            importance, master_comment, reviewed_by, reviewed_at, created_at,
            note_path, note_commit, note_error
            """;

    private final JdbcClient jdbc;

    public SubmissionRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /** Новая заявка от вошедшего игрока; возвращает её номер. */
    public long insert(Author author, String playerName, Story story) {
        return jdbc.sql("""
                        INSERT INTO submission
                            (author_provider, author_id, author_login, player_name,
                             title, character_name, epoch, world_year, what_happened, contemporaries)
                        VALUES (:provider, :authorId, :authorLogin, :player,
                                :title, :character, :epoch, :year, :what, :contemporaries)
                        RETURNING id
                        """)
                .param("provider", author.provider())
                .param("authorId", author.id())
                .param("authorLogin", author.login())
                .param("player", playerName)
                .param("title", story.title())
                .param("character", story.characterName())
                .param("epoch", story.epoch())
                .param("year", story.year())
                .param("what", story.whatHappened())
                .param("contemporaries", story.contemporaries())
                .query(Long.class)
                .single();
    }

    public Optional<Submission> find(long id) {
        return jdbc.sql("SELECT " + COLUMNS + " FROM submission WHERE id = :id")
                .param("id", id)
                .query(SubmissionRepository::map)
                .optional();
    }

    /** Заявки с этим статусом: на проверке — сначала старые (по очереди), решённые — сначала новые. */
    public List<Submission> list(Status status, int limit) {
        String order = status == Status.PENDING ? "created_at ASC" : "reviewed_at DESC";
        return jdbc.sql("SELECT " + COLUMNS + " FROM submission WHERE status = :status ORDER BY " + order + " LIMIT :limit")
                .param("status", status.name())
                .param("limit", limit)
                .query(SubmissionRepository::map)
                .list();
    }

    /** Заявки одного автора, новые сверху — для страницы «Мои заявки». */
    public List<Submission> listByAuthor(String provider, String id, int limit) {
        return jdbc.sql("SELECT " + COLUMNS + " FROM submission"
                        + " WHERE author_provider = :provider AND author_id = :author ORDER BY created_at DESC LIMIT :limit")
                .param("provider", provider)
                .param("author", id)
                .param("limit", limit)
                .query(SubmissionRepository::map)
                .list();
    }

    /** Сколько заявок в каждом статусе — для вкладок на странице модерации. */
    public Map<Status, Long> countByStatus() {
        Map<Status, Long> counts = new EnumMap<>(Status.class);
        for (Status s : Status.values()) {
            counts.put(s, 0L);
        }
        jdbc.sql("SELECT status, count(*) AS n FROM submission GROUP BY status")
                .query((rs, row) -> Map.entry(Status.valueOf(rs.getString("status")), rs.getLong("n")))
                .list()
                .forEach(e -> counts.put(e.getKey(), e.getValue()));
        return counts;
    }

    /** Сохранить правки мастера. Только пока заявка на проверке; {@code false} — заявки нет или она уже решена. */
    public boolean saveEdits(long id, Story edits) {
        return jdbc.sql("""
                        UPDATE submission SET
                            edited_title = :title, edited_character_name = :character, edited_epoch = :epoch,
                            edited_world_year = :year, edited_what_happened = :what, edited_contemporaries = :contemporaries
                        WHERE id = :id AND status = 'PENDING'
                        """)
                .param("title", edits.title())
                .param("character", edits.characterName())
                .param("epoch", edits.epoch())
                .param("year", edits.year())
                .param("what", edits.whatHappened())
                .param("contemporaries", edits.contemporaries())
                .param("id", id)
                .update() == 1;
    }

    /**
     * Решение мастера. {@code AND status = 'PENDING'} в запросе — защита от двух мастеров сразу:
     * если другой мастер уже решил эту заявку, наш UPDATE не найдёт строку и вернёт {@code false}.
     */
    public boolean decide(long id, Status decision, String importance, String comment, String master) {
        if (decision == Status.PENDING) {
            throw new IllegalArgumentException("Решение не может быть «на проверке»");
        }
        return jdbc.sql("""
                        UPDATE submission
                        SET status = :status, importance = :importance, master_comment = :comment,
                            reviewed_by = :master, reviewed_at = now()
                        WHERE id = :id AND status = 'PENDING'
                        """)
                .param("status", decision.name())
                .param("importance", importance)
                .param("comment", comment)
                .param("master", master)
                .param("id", id)
                .update() == 1;
    }

    /** Заметка создана: запоминаем путь и коммит, прошлую ошибку стираем. */
    public void markNoteCreated(long id, String path, String commit) {
        jdbc.sql("UPDATE submission SET note_path = :path, note_commit = :commit, note_error = NULL WHERE id = :id")
                .param("path", path)
                .param("commit", commit)
                .param("id", id)
                .update();
    }

    /** Заметку создать не удалось — запоминаем почему, чтобы мастер увидел и нажал «Повторить». */
    public void markNoteFailed(long id, String error) {
        jdbc.sql("UPDATE submission SET note_error = :error WHERE id = :id AND note_path IS NULL")
                .param("error", error)
                .param("id", id)
                .update();
    }

    private static Submission map(ResultSet rs, int row) throws SQLException {
        return new Submission(
                rs.getLong("id"),
                Status.valueOf(rs.getString("status")),
                rs.getString("player_name"),
                rs.getString("author_provider"),
                rs.getString("author_login"),
                new Story(rs.getString("title"), rs.getString("character_name"), rs.getString("epoch"),
                        rs.getObject("world_year", Integer.class), rs.getString("what_happened"),
                        rs.getString("contemporaries")),
                new Story(rs.getString("edited_title"), rs.getString("edited_character_name"),
                        rs.getString("edited_epoch"), rs.getObject("edited_world_year", Integer.class),
                        rs.getString("edited_what_happened"), rs.getString("edited_contemporaries")),
                rs.getString("importance"),
                rs.getString("master_comment"),
                rs.getString("reviewed_by"),
                instant(rs.getTimestamp("reviewed_at")),
                instant(rs.getTimestamp("created_at")),
                new Submission.Note(rs.getString("note_path"), rs.getString("note_commit"), rs.getString("note_error")));
    }

    private static Instant instant(Timestamp ts) {
        return ts == null ? null : ts.toInstant();
    }
}
