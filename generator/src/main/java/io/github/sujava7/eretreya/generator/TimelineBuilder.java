package io.github.sujava7.eretreya.generator;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;

import io.github.sujava7.eretreya.core.Chronology;
import io.github.sujava7.eretreya.core.Note;
import io.github.sujava7.eretreya.core.Vault;
import io.github.sujava7.eretreya.core.WikiLink;

/**
 * Данные для линии времени ({@code timeline.json}).
 *
 * <p>Только канон: апокрифы живут в своём разделе. Скрытых заметок в {@link Vault} нет вовсе,
 * поэтому сюда они попасть не могут. Адреса страниц — от корня сайта.
 *
 * <p>Формат:
 * <pre>
 * { "now": 14,
 *   "epochs":    [{name, url, start, end, style, color, summary}],
 *   "events":    [{name, url, year, yearEnd, pos, importance, when, summary, place, clans: [id]}],
 *   "clans":     [{id, name, url, race, founded, extinct, parent, color, people: [{name, url, year}]}],
 *   "relations": [{a, b, kind, from, to, event, eventUrl}] }
 * </pre>
 * {@code pos} — дробный год: сезон сдвигает событие внутри года (весна — первая четверть и т. д.).
 */
final class TimelineBuilder {

    private final Vault vault;
    /** Адрес страницы заметки от корня сайта или пусто, если страницы нет. */
    private final Function<Note, Optional<String>> url;

    TimelineBuilder(Vault vault, Function<Note, Optional<String>> url) {
        this.vault = vault;
        this.url = url;
    }

    Map<String, Object> build(Integer nowYear) {
        Map<String, Object> data = new LinkedHashMap<>();
        List<Note.Event> events = vault.all(Note.Event.class).stream()
                .filter(Note::canon).filter(e -> e.year() != null)
                .sorted(Chronology.BY_TIME).toList();

        Integer now = nowYear;
        if (now == null) {
            now = events.isEmpty() ? 0 : events.getLast().year();
        }
        data.put("now", now);
        data.put("epochs", epochs());
        data.put("events", events.stream().map(this::event).toList());
        data.put("clans", clans());
        data.put("relations", relations());
        return data;
    }

    private List<Object> epochs() {
        return vault.all(Note.Epoch.class).stream()
                .filter(Note::canon).filter(e -> e.start() != null)
                .sorted(Comparator.comparing(Note.Epoch::start))
                .map(e -> {
                    Map<String, Object> m = base(e);
                    m.put("start", e.start());
                    m.put("end", e.end()); // null = идёт сейчас
                    m.put("style", e.style());
                    m.put("color", e.color());
                    return (Object) m;
                }).toList();
    }

    private Map<String, Object> event(Note.Event e) {
        Map<String, Object> m = base(e);
        m.put("year", e.year());
        m.put("yearEnd", e.yearEnd());
        m.put("pos", position(e));
        m.put("importance", e.importance().key());
        m.put("when", SiteGenerator.when(e));
        m.put("place", e.place() == null ? null : name(e.place()));
        m.put("clans", e.clans().stream().map(this::clanId).flatMap(Optional::stream).toList());
        return m;
    }

    /** Дробный год: без сезона — начало года, весна — 1/8, лето — 3/8, осень — 5/8, зима — 7/8. */
    static double position(Note.Event e) {
        double pos = e.year();
        if (e.season() != null) {
            pos += (e.season().ordinal() + 0.5) / 4.0;
        }
        return pos;
    }

    private List<Object> clans() {
        List<Object> result = new ArrayList<>();
        for (Note.Clan c : vault.all(Note.Clan.class)) {
            if (!c.canon() || c.founded() == null) {
                continue;
            }
            Map<String, Object> m = base(c);
            m.put("id", Slugs.slug(c.name()));
            m.put("race", c.race() == null ? null : name(c.race()));
            m.put("founded", c.founded());
            m.put("extinct", c.extinct());
            m.put("parent", c.branchOf() == null ? null : clanId(c.branchOf()).orElse(null));
            m.put("color", c.color());
            // Ключевые персонажи рода: точки на дорожке рода
            m.put("people", vault.all(Note.Character.class).stream()
                    .filter(Note::canon).filter(Note.Character::key)
                    .filter(p -> vault.pointsTo(p.clan(), c))
                    .map(p -> {
                        Map<String, Object> pm = base(p);
                        pm.put("year", p.appeared());
                        return (Object) pm;
                    }).toList());
            result.add(m);
        }
        return result;
    }

    /** Связи родов без повторов: одна и та же связь могла быть описана у обоих родов. */
    private List<Object> relations() {
        List<Object> result = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        for (Note.Clan c : vault.all(Note.Clan.class)) {
            if (!c.canon()) {
                continue;
            }
            for (Note.Relation r : c.relations()) {
                Optional<String> a = Optional.of(Slugs.slug(c.name()));
                Optional<String> b = clanId(r.clan());
                if (b.isEmpty() || r.from() == null) {
                    continue;
                }
                String first = a.get().compareTo(b.get()) < 0 ? a.get() : b.get();
                String second = first.equals(a.get()) ? b.get() : a.get();
                if (!seen.add(first + "|" + second + "|" + r.kind() + "|" + r.from())) {
                    continue;
                }
                Map<String, Object> m = new LinkedHashMap<>();
                m.put("a", a.get());
                m.put("b", b.get());
                m.put("kind", r.kind().key());
                m.put("from", r.from());
                m.put("to", r.to());
                m.put("event", r.event() == null ? null : name(r.event()));
                m.put("eventUrl", r.event() == null ? null
                        : vault.resolve(r.event()).flatMap(url).orElse(null));
                result.add(m);
            }
        }
        return result;
    }

    private Map<String, Object> base(Note n) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("name", n.name());
        m.put("url", url.apply(n).orElse(null));
        m.put("summary", n.info().summary());
        return m;
    }

    /** id рода для связей между дорожками; пусто, если род не найден или это не род. */
    private Optional<String> clanId(WikiLink link) {
        return vault.resolve(link).filter(Note.Clan.class::isInstance).filter(Note::canon)
                .map(n -> Slugs.slug(n.name()));
    }

    private String name(WikiLink link) {
        return vault.resolve(link).map(Note::name).orElse(link.target());
    }
}
