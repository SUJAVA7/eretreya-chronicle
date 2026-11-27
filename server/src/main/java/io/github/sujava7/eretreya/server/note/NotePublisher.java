package io.github.sujava7.eretreya.server.note;

import java.util.Optional;

import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;

import io.github.sujava7.eretreya.server.submission.Submission;
import io.github.sujava7.eretreya.server.submission.SubmissionRepository;

/**
 * Одобренная заявка → новая заметка в хранилище.
 *
 * <p>Вызывается ПОСЛЕ того, как одобрение записано в базу, вне транзакции: пока идёт запрос к GitHub,
 * база не держит блокировку. Если GitHub недоступен, заявка остаётся одобренной, а в базе запоминается
 * ошибка — мастер увидит её и нажмёт «Повторить».
 */
@Service
public class NotePublisher {

    /** Чем закончилось: путь созданной заметки или понятное объяснение для мастера. */
    public record Result(boolean created, String path, String message) {
    }

    private static final int MAX_SAME_NAME = 20;

    private final VaultClient vault;
    private final SubmissionRepository repository;

    public NotePublisher(VaultClient vault, SubmissionRepository repository) {
        this.vault = vault;
        this.repository = repository;
    }

    public Result publish(Submission s) {
        if (!s.noteMissing()) {
            return new Result(s.note().created(), s.note().path(), "Заметка уже есть или заявка не одобрена.");
        }
        if (!vault.configured()) {
            return fail(s, "Хранилище не подключено: на сервере не задан токен VAULT_TOKEN.");
        }
        String base = vault.settings().folder() + "/" + NoteWriter.fileName(s);
        String content = NoteWriter.markdown(s);
        String message = "Летопись: «%s» — заявка №%d игрока %s, одобрил %s"
                .formatted(NoteWriter.fileName(s), s.id(), s.playerName(), s.reviewedBy());
        try {
            // Имя занято — пробуем «Название (2)», «Название (3)»… Существующую заметку не трогаем никогда.
            for (int i = 1; i <= MAX_SAME_NAME; i++) {
                String path = base + (i == 1 ? "" : " (" + i + ")") + ".md";
                if (vault.exists(path)) {
                    continue;
                }
                Optional<String> commit = vault.create(path, content, message);
                if (commit.isPresent()) {
                    repository.markNoteCreated(s.id(), path, commit.get());
                    return new Result(true, path, "Заметка «" + path + "» создана, сайт обновится через пару минут.");
                }
                // 422: кто-то создал файл с этим именем между проверкой и созданием — берём следующее имя
            }
            return fail(s, "В хранилище уже " + MAX_SAME_NAME + " заметок с таким названием — переименуй событие.");
        } catch (RestClientResponseException e) {
            return fail(s, switch (e.getStatusCode().value()) {
                case 401 -> "GitHub не принял токен VAULT_TOKEN: он неверный или истёк.";
                case 403, 404 -> "У токена VAULT_TOKEN нет права записи в " + vault.settings().repo() + ".";
                default -> "GitHub ответил ошибкой " + e.getStatusCode().value() + ". Попробуй ещё раз позже.";
            });
        } catch (RestClientException e) {
            return fail(s, "Не удалось связаться с GitHub. Попробуй ещё раз позже.");
        }
    }

    private Result fail(Submission s, String message) {
        repository.markNoteFailed(s.id(), message);
        return new Result(false, null, message);
    }
}
