package io.github.sujava7.eretreya.server.moderation;

import java.util.List;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.core.user.OAuth2User;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import io.github.sujava7.eretreya.server.note.NotePublisher;
import io.github.sujava7.eretreya.server.submission.Submission;
import io.github.sujava7.eretreya.server.submission.Submission.Status;
import io.github.sujava7.eretreya.server.submission.Submission.Story;
import io.github.sujava7.eretreya.server.submission.SubmissionService;
import io.github.sujava7.eretreya.server.submission.SubmissionService.Outcome;

/**
 * Страница модерации для мастеров. Доступ — только после входа через GitHub (см. SecurityConfig).
 *
 * <p>После каждого действия делаем редирект (шаблон Post/Redirect/Get): если мастер обновит
 * страницу, браузер не отправит «Одобрить» второй раз.
 */
@Controller
public class ModerationController {

    /** Что приходит из формы на странице заявки. */
    public record EditForm(String title, String characterName, String epoch, Integer year,
                           String whatHappened, String contemporaries, String importance, String comment,
                           String action) {

        Story story() {
            return new Story(title, characterName, epoch, year, whatHappened, contemporaries);
        }
    }

    private final SubmissionService service;
    private final NotePublisher notes;
    private final String siteUrl;
    private final Dates dates;

    public ModerationController(SubmissionService service, NotePublisher notes, Dates dates,
                                @Value("${eretreya.site-url:}") String siteUrl) {
        this.service = service;
        this.notes = notes;
        this.dates = dates;
        this.siteUrl = siteUrl.isBlank() ? null : siteUrl;
    }

    /** Ссылка «← в летопись» в шапке всех страниц модерации (null — ссылки нет). */
    @ModelAttribute("siteUrl")
    String siteUrl() {
        return siteUrl;
    }

    /**
     * Сезонная тема всех страниц модерации: {@code <html th:data-season="${season}">}.
     * Через модель, а не {@code ${@dates.season()}} прямо в шаблоне: в атрибутах вроде data-* Thymeleaf
     * из соображений безопасности не разрешает обращаться к бинам.
     */
    @ModelAttribute("season")
    String season() {
        return dates.season();
    }

    @GetMapping("/")
    public String root() {
        return "redirect:/moderatsiya";
    }

    @GetMapping("/moderatsiya")
    public String list(@RequestParam(defaultValue = "PENDING") Status status, Model model,
                       @AuthenticationPrincipal OAuth2User master) {
        model.addAttribute("status", status);
        model.addAttribute("statuses", List.of(Status.values()));
        model.addAttribute("counts", service.counts());
        model.addAttribute("submissions", service.list(status));
        model.addAttribute("master", master.getName());
        return "moderation/list";
    }

    @GetMapping("/moderatsiya/{id}")
    public String show(@PathVariable long id, Model model, @AuthenticationPrincipal OAuth2User master,
                       RedirectAttributes flash) {
        var found = service.find(id);
        if (found.isEmpty()) {
            flash.addFlashAttribute("error", "Заявки №" + id + " нет.");
            return "redirect:/moderatsiya";
        }
        Submission s = found.get();
        model.addAttribute("s", s);
        model.addAttribute("current", s.current());
        model.addAttribute("importances", Submission.IMPORTANCE);
        model.addAttribute("master", master.getName());
        return "moderation/detail";
    }

    @PostMapping("/moderatsiya/{id}")
    public String act(@PathVariable long id, @ModelAttribute EditForm form, BindingResult binding,
                      @AuthenticationPrincipal OAuth2User master, RedirectAttributes flash) {
        if (binding.hasErrors()) {
            // Единственное поле, где можно ошибиться в формате, — год (не число)
            flash.addFlashAttribute("error", "Год должен быть числом.");
            return "redirect:/moderatsiya/" + id;
        }
        String who = master.getName();
        if ("publish".equals(form.action())) {
            return publish(id, flash);
        }
        Outcome outcome = switch (form.action() == null ? "" : form.action()) {
            case "approve" -> service.approve(id, form.story(), form.importance(), form.comment(), who);
            case "reject" -> service.reject(id, form.comment(), who);
            default -> service.saveEdits(id, form.story());
        };
        if (outcome == Outcome.DONE && "approve".equals(form.action())) {
            // Одобрение уже в базе. Теперь — заметка в хранилище (вне транзакции, см. NotePublisher)
            return publish(id, flash);
        }
        if (outcome == Outcome.DONE) {
            flash.addFlashAttribute("message", switch (form.action() == null ? "" : form.action()) {
                case "approve" -> "Заявка №" + id + " одобрена.";
                case "reject" -> "Заявка №" + id + " отклонена.";
                default -> "Правки сохранены.";
            });
            return "approve".equals(form.action()) || "reject".equals(form.action())
                    ? "redirect:/moderatsiya" : "redirect:/moderatsiya/" + id;
        }
        flash.addFlashAttribute("error", switch (outcome) {
            case NOT_FOUND -> "Заявки №" + id + " нет.";
            case ALREADY_DECIDED -> "Эту заявку уже решил другой мастер.";
            case COMMENT_REQUIRED -> "Чтобы отклонить, напиши игроку, почему.";
            case REQUIRED_FIELD_CLEARED -> "Название и «Что произошло» не могут быть пустыми.";
            case EPOCH_AND_YEAR_REQUIRED -> "Перед одобрением укажи эпоху и год — без них событие не встанет на линию времени. Правки сохранены.";
            case IMPORTANCE_INVALID -> "Выбери важность: малое, важное или великое.";
            case DONE -> throw new IllegalStateException();
        });
        return "redirect:/moderatsiya/" + id;
    }

    /** Создать заметку для одобренной заявки (сразу после одобрения или кнопкой «Повторить»). */
    private String publish(long id, RedirectAttributes flash) {
        var found = service.find(id);
        if (found.isEmpty()) {
            flash.addFlashAttribute("error", "Заявки №" + id + " нет.");
            return "redirect:/moderatsiya";
        }
        NotePublisher.Result result = notes.publish(found.get());
        if (result.created()) {
            flash.addFlashAttribute("message", "Заявка №" + id + " одобрена. " + result.message());
            return "redirect:/moderatsiya";
        }
        flash.addFlashAttribute("error", "Заявка №" + id + " одобрена, но заметка не создана. " + result.message());
        return "redirect:/moderatsiya/" + id;
    }

    /**
     * Сюда попадают: вошедший не мастер, кто открыл модерацию; неудачный вход; выход.
     * Spring Security пересылает сюда и POST-запросы (если не мастер нажал кнопку), поэтому RequestMapping, а не GetMapping.
     */
    @RequestMapping("/vhod-zapreshchen")
    public String denied(@AuthenticationPrincipal OAuth2User user, Model model) {
        model.addAttribute("login", user == null ? null : user.getName());
        model.addAttribute("siteUrl", siteUrl);
        return "denied";
    }
}
