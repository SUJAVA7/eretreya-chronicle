package io.github.sujava7.eretreya.server.security;

import java.io.IOException;
import java.net.URI;
import java.util.List;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;

import org.springframework.security.core.Authentication;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.oauth2.client.authentication.OAuth2AuthenticationToken;
import org.springframework.security.oauth2.core.user.OAuth2User;
import org.springframework.security.web.authentication.AuthenticationFailureHandler;
import org.springframework.security.web.authentication.AuthenticationSuccessHandler;
import org.springframework.security.web.authentication.SavedRequestAwareAuthenticationSuccessHandler;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;

import io.github.sujava7.eretreya.server.EretreyaServer.Settings;

/**
 * Вход с сайта летописи.
 *
 * <ol>
 *   <li>Кнопка «Войти» на сайте ведёт сюда: {@code /vhod?nazad=<страница сайта>}. Запоминаем страницу
 *       в сессии и показываем выбор: GitHub, Discord или Google (только те, для которых заданы ключи;
 *       если способ один — сразу туда). {@code &cherez=discord} — сразу в Discord.</li>
 *   <li>Служба возвращает человека на сервер (Spring Security сам проверяет её ответ).</li>
 *   <li>Если вход начался с сайта — возвращаем на ту же страницу сайта с одноразовым кодом
 *       ({@code #kod=…}), сайт обменяет его на пропуск. Если мастер входил прямо на сервере —
 *       ведём, куда он шёл (на модерацию).</li>
 * </ol>
 */
@Controller
public class SiteLogin implements AuthenticationSuccessHandler, AuthenticationFailureHandler {

    private static final String RETURN_TO = SiteLogin.class.getName() + ".nazad";

    private final String siteOrigin;
    private final AccountUserService users;
    private final LoginCodes codes;
    private final LoginProviders providers;
    private final AuthenticationSuccessHandler direct = new SavedRequestAwareAuthenticationSuccessHandler();

    public SiteLogin(Settings settings, AccountUserService users, LoginCodes codes, LoginProviders providers) {
        this.siteOrigin = settings.siteOrigin().replaceAll("/+$", "");
        this.users = users;
        this.codes = codes;
        this.providers = providers;
    }

    @GetMapping("/vhod")
    public String start(@RequestParam(required = false) String nazad, @RequestParam(required = false) String cherez,
                        HttpSession session, Model model) {
        String back = siteAddress(nazad);
        if (back == null) {
            // Не страница нашего сайта — никуда не возвращаем. Иначе кто угодно мог бы сделать ссылку
            // «войти и отправиться на мой сайт» с кодом входа в адресе (open redirect).
            return "redirect:" + siteOrigin + "/";
        }
        session.setAttribute(RETURN_TO, back);
        List<LoginProviders.Way> ways = providers.available();
        if (ways.size() == 1) {
            return "redirect:/oauth2/authorization/" + ways.getFirst().id();
        }
        for (LoginProviders.Way way : ways) {
            if (way.id().equals(cherez)) {
                return "redirect:/oauth2/authorization/" + way.id();
            }
        }
        model.addAttribute("ways", ways);
        model.addAttribute("back", back);
        return "vhod";
    }

    /** Адрес страницы сайта без «#…» или {@code null}, если это не наш сайт. */
    String siteAddress(String url) {
        if (url == null) {
            return null;
        }
        String withoutFragment = url.split("#", 2)[0];
        try {
            URI uri = URI.create(withoutFragment);
            String origin = uri.getScheme() + "://" + uri.getRawAuthority();
            // Сравниваем начало адреса целиком: «https://sujava7.github.io.evil.com» не пройдёт
            return origin.equals(siteOrigin) && uri.getRawUserInfo() == null ? withoutFragment : null;
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    @Override
    public void onAuthenticationSuccess(HttpServletRequest request, HttpServletResponse response,
                                        Authentication authentication) throws IOException, jakarta.servlet.ServletException {
        String back = takeReturnAddress(request);
        if (back == null) {
            direct.onAuthenticationSuccess(request, response, authentication);
            return;
        }
        // Через какую службу вошёл — имя регистрации из application.yml: github, discord или google
        String provider = ((OAuth2AuthenticationToken) authentication).getAuthorizedClientRegistrationId();
        Player player = users.player(provider, (OAuth2User) authentication.getPrincipal());
        response.sendRedirect(back + "#kod=" + codes.issue(player));
    }

    @Override
    public void onAuthenticationFailure(HttpServletRequest request, HttpServletResponse response,
                                        AuthenticationException exception) throws IOException {
        // Например, человек нажал в GitHub или Discord «Отмена». Возвращаем туда, откуда пришёл, с пометкой.
        String back = takeReturnAddress(request);
        response.sendRedirect(back != null ? back + "#vhod=otmenen" : request.getContextPath() + "/vhod-zapreshchen");
    }

    private static String takeReturnAddress(HttpServletRequest request) {
        HttpSession session = request.getSession(false);
        if (session == null) {
            return null;
        }
        Object back = session.getAttribute(RETURN_TO);
        session.removeAttribute(RETURN_TO);
        return back instanceof String s ? s : null;
    }
}
