package io.github.sujava7.eretreya.server.moderation;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.bind.annotation.ModelAttribute;

import io.github.sujava7.eretreya.server.security.SiteLogin;

/**
 * Общее для всех страниц сервера (модерация, вход): сезонная тема и ссылка «← в летопись».
 * {@code @ControllerAdvice} добавляет эти значения в модель каждой страницы этих контроллеров.
 */
@ControllerAdvice(assignableTypes = {ModerationController.class, SiteLogin.class})
public class PageModel {

    private final Dates dates;
    private final String siteUrl;

    public PageModel(Dates dates, @Value("${eretreya.site-url:}") String siteUrl) {
        this.dates = dates;
        this.siteUrl = siteUrl.isBlank() ? null : siteUrl;
    }

    /**
     * Сезонная тема: {@code <html th:data-season="${season}">}.
     * Через модель, а не {@code ${@dates.season()}} прямо в шаблоне: в атрибутах вроде data-* Thymeleaf
     * из соображений безопасности не разрешает обращаться к бинам.
     */
    @ModelAttribute("season")
    String season() {
        return dates.season();
    }

    /** Ссылка «← в летопись» (null — ссылки нет). */
    @ModelAttribute("siteUrl")
    String siteUrl() {
        return siteUrl;
    }
}
