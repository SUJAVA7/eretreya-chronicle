package io.github.sujava7.eretreya.server.security;

import java.io.IOException;
import java.net.URI;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;

import org.springframework.security.core.Authentication;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.oauth2.core.user.OAuth2User;
import org.springframework.security.web.authentication.AuthenticationFailureHandler;
import org.springframework.security.web.authentication.AuthenticationSuccessHandler;
import org.springframework.security.web.authentication.SavedRequestAwareAuthenticationSuccessHandler;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;

import io.github.sujava7.eretreya.server.EretreyaServer.Settings;

/**
 * Вход с сайта летописи.
 *
 * <ol>
 *   <li>Кнопка «Войти» на сайте ведёт сюда: {@code /vhod?nazad=<страница сайта>}. Запоминаем страницу
 *       в сессии и отправляем на GitHub.</li>
 *   <li>GitHub возвращает человека на сервер (Spring Security сам проверяет ответ GitHub).</li>
 *   <li>Если вход начался с сайта — возвращаем на ту же страницу сайта с одноразовым кодом
 *       ({@code #kod=…}), сайт обменяет его на пропуск. Если мастер входил прямо на сервере —
 *       ведём, куда он шёл (на модерацию).</li>
 * </ol>
 */
@Controller
public class SiteLogin implements AuthenticationSuccessHandler, AuthenticationFailureHandler {

    private static final String RETURN_TO = SiteLogin.class.getName() + ".nazad";

    private final String siteOrigin;
    private final GithubUserService users;
    private final LoginCodes codes;
    private final AuthenticationSuccessHandler direct = new SavedRequestAwareAuthenticationSuccessHandler();

    public SiteLogin(Settings settings, GithubUserService users, LoginCodes codes) {
        this.siteOrigin = settings.siteOrigin().replaceAll("/+$", "");
        this.users = users;
        this.codes = codes;
    }

    @GetMapping("/vhod")
    public String start(@RequestParam(required = false) String nazad, HttpSession session) {
        String back = siteAddress(nazad);
        if (back == null) {
            // Не страница нашего сайта — никуда не возвращаем. Иначе кто угодно мог бы сделать ссылку
            // «войти и отправиться на мой сайт» с кодом входа в адресе (open redirect).
            return "redirect:" + siteOrigin + "/";
        }
        session.setAttribute(RETURN_TO, back);
        return "redirect:/oauth2/authorization/github";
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
        Player player = users.player((OAuth2User) authentication.getPrincipal());
        response.sendRedirect(back + "#kod=" + codes.issue(player));
    }

    @Override
    public void onAuthenticationFailure(HttpServletRequest request, HttpServletResponse response,
                                        AuthenticationException exception) throws IOException {
        // Например, человек нажал на GitHub «Cancel». Возвращаем туда, откуда пришёл, с пометкой.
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
