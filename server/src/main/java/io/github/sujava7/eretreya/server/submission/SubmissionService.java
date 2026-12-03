package io.github.sujava7.eretreya.server.submission;

import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import io.github.sujava7.eretreya.server.submission.Submission.Status;
import io.github.sujava7.eretreya.server.submission.Submission.Story;

/**
 * Правила работы с заявками: что можно, что нельзя, в каком порядке.
 * Контроллеры (форма игрока и страница модерации) ходят только сюда, а не в базу напрямую.
 */
@Service
public class SubmissionService {

    /** Чем закончилось действие мастера — контроллер превращает это в понятное сообщение. */
    public enum Outcome {
        DONE, NOT_FOUND, ALREADY_DECIDED, COMMENT_REQUIRED, REQUIRED_FIELD_CLEARED,
        /** Без эпохи и года событие не встанет на линию времени — одобрять рано. */
        EPOCH_AND_YEAR_REQUIRED,
        IMPORTANCE_INVALID
    }

    private final SubmissionRepository repository;

    public SubmissionService(SubmissionRepository repository) {
        this.repository = repository;
    }

    public long submit(Author author, String playerName, Story story) {
        return repository.insert(author, Text.clean(playerName), clean(story));
    }

    /** Заявки игрока для страницы «Мои заявки» (последние 100 — больше там читать неудобно). */
    public List<Submission> byAuthor(Author author) {
        return repository.listByAuthor(author.provider(), author.id(), 100);
    }

    public Optional<Submission> find(long id) {
        return repository.find(id);
    }

    public List<Submission> list(Status status) {
        return repository.list(status, 200);
    }

    public Map<Status, Long> counts() {
        return repository.countByStatus();
    }

    /** Сохранить правки, не принимая решения (мастер ещё думает или советуется с другими). */
    @Transactional
    public Outcome saveEdits(long id, Story form) {
        Optional<Submission> found = repository.find(id);
        if (found.isEmpty()) {
            return Outcome.NOT_FOUND;
        }
        if (found.get().status() != Status.PENDING) {
            return Outcome.ALREADY_DECIDED;
        }
        Story edits = diff(found.get().original(), clean(form));
        if ("".equals(edits.title()) || "".equals(edits.whatHappened())) {
            return Outcome.REQUIRED_FIELD_CLEARED;
        }
        return repository.saveEdits(id, edits) ? Outcome.DONE : Outcome.ALREADY_DECIDED;
    }

    /**
     * Одобрить с правками. Правки и решение — одна транзакция: либо сохранится всё, либо ничего
     * (не бывает «одобрено, но правки потерялись»).
     */
    @Transactional
    public Outcome approve(long id, Story form, String importance, String comment, String master) {
        if (importance == null || !Submission.IMPORTANCE.contains(importance)) {
            return Outcome.IMPORTANCE_INVALID;
        }
        Outcome saved = saveEdits(id, form);
        if (saved != Outcome.DONE) {
            return saved;
        }
        // Проверяем итоговый текст (с правками): эпоху и год мастер мог дописать прямо сейчас
        Story current = repository.find(id).orElseThrow().current();
        if (current.epoch() == null || current.year() == null) {
            return Outcome.EPOCH_AND_YEAR_REQUIRED; // правки при этом сохранены — мастеру не придётся вводить их заново
        }
        return repository.decide(id, Status.APPROVED, importance, Text.clean(comment), master)
                ? Outcome.DONE : Outcome.ALREADY_DECIDED;
    }

    /** Отклонить. Игрок должен понять, почему, — поэтому без комментария нельзя. */
    @Transactional
    public Outcome reject(long id, String comment, String master) {
        String reason = Text.clean(comment);
        if (reason == null) {
            return Outcome.COMMENT_REQUIRED;
        }
        if (repository.find(id).isEmpty()) {
            return Outcome.NOT_FOUND;
        }
        return repository.decide(id, Status.REJECTED, null, reason, master) ? Outcome.DONE : Outcome.ALREADY_DECIDED;
    }

    /**
     * Что мастер изменил по сравнению с текстом игрока. Неизменённые поля — {@code null},
     * очищенные — пустая строка. Так в базе видно ровно то, что поправили.
     */
    static Story diff(Story original, Story form) {
        return new Story(
                changed(original.title(), form.title()),
                changed(original.characterName(), form.characterName()),
                changed(original.epoch(), form.epoch()),
                Objects.equals(original.year(), form.year()) ? null : form.year(),
                changed(original.whatHappened(), form.whatHappened()),
                changed(original.contemporaries(), form.contemporaries()));
    }

    private static String changed(String original, String value) {
        if (Objects.equals(original, value)) {
            return null;
        }
        return value == null ? "" : value;
    }

    static Story clean(Story s) {
        return new Story(Text.clean(s.title()), Text.clean(s.characterName()), Text.clean(s.epoch()), s.year(),
                Text.cleanMultiline(s.whatHappened()), Text.cleanMultiline(s.contemporaries()));
    }
}
