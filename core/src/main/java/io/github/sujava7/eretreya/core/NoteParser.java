package io.github.sujava7.eretreya.core;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.snakeyaml.engine.v2.api.Load;
import org.snakeyaml.engine.v2.api.LoadSettings;
import org.snakeyaml.engine.v2.exceptions.YamlEngineException;

/**
 * Превращает текст одной заметки в {@link Note}.
 *
 * <p>Порядок важен: сначала проверяем {@code скрыто}. Скрытую заметку дальше не разбираем вообще и
 * предупреждений по ней не выдаём: журнал сборки в GitHub Actions публичный, и в нём не должно
 * быть ни слова из тайн мастеров.
 */
public final class NoteParser {

    /** Результат разбора: заметка, скрытая заметка или ошибка (тогда причина уже в предупреждениях). */
    public sealed interface Result {
        record Parsed(Note note) implements Result { }

        /** Скрытая заметка: запоминаем только имена, чтобы ссылки на неё не считались «ещё не написанными». */
        record Hidden(String name, List<String> aliases) implements Result { }

        record Failed() implements Result { }
    }

    /** Блок полей: от первой строки «---» до следующей строки «---». */
    private static final Pattern FRONTMATTER = Pattern.compile("\\A---[ \\t]*\\n(.*?)\\n?^---[ \\t]*$\\n?", Pattern.DOTALL | Pattern.MULTILINE);

    private NoteParser() {
    }

    /**
     * @param file     путь относительно корня хранилища через «/», например {@code Летопись/Пробуждение Отца.md}
     * @param text     содержимое файла
     * @param warnings сюда добавляются предупреждения
     */
    public static Result parse(String file, String text, List<BuildWarning> warnings) {
        String name = nameOf(file);
        text = normalize(text);

        Matcher m = FRONTMATTER.matcher(text);
        if (!m.find()) {
            warnings.add(new BuildWarning(file, "нет полей в начале заметки (блока между строками «---»)"));
            return new Result.Failed();
        }
        Map<String, Object> values;
        try {
            Object yaml = new Load(LoadSettings.builder().build()).loadFromString(m.group(1));
            if (yaml == null) {
                values = Map.of();
            } else if (yaml instanceof Map<?, ?> map) {
                @SuppressWarnings("unchecked")
                Map<String, Object> cast = (Map<String, Object>) map;
                values = cast;
            } else {
                warnings.add(new BuildWarning(file, "поля заметки должны быть вида «имя: значение»"));
                return new Result.Failed();
            }
        } catch (YamlEngineException e) {
            warnings.add(new BuildWarning(file, "ошибка в записи полей: " + firstLine(e.getMessage())));
            return new Result.Failed();
        }
        String body = text.substring(m.end());
        Fields f = new Fields(values, file, warnings);

        // 1. Скрыто? Если поле сломано — на всякий случай считаем заметку скрытой: лучше не показать, чем выдать тайну.
        Boolean hidden = f.yesNo("скрыто");
        if (hidden == null) {
            f.warn("пока поле «скрыто» не исправлено, заметка не попадёт на сайт");
        }
        if (hidden == null || hidden) {
            List<String> aliases = new Fields(values, file, new ArrayList<>()).texts("aliases");
            return new Result.Hidden(name, aliases);
        }

        // 2. Тип
        String typeKey = f.text("тип");
        if (typeKey == null) {
            f.warn("нет поля «тип» — заметка пропущена");
            return new Result.Failed();
        }
        NoteType type = NoteType.fromKey(typeKey).orElse(null);
        if (type == null) {
            f.warn("неизвестный «тип: " + typeKey + "» — допустимо: событие, персонаж, род, раса, место, эпоха, сессия, творчество, сейчас");
            return new Result.Failed();
        }
        String folder = file.contains("/") ? file.substring(0, file.indexOf('/')) : "";
        if (!folder.equals(type.folder())) {
            f.warn("заметки с «тип: " + type.key() + "» обычно лежат в "
                    + (type.folder().isEmpty() ? "корне хранилища" : "папке «" + type.folder() + "»"));
        }

        // 3. Канон
        Boolean canon = f.yesNo("канон");
        if (canon == null) {
            f.warn("пока поле «канон» не исправлено, заметка показывается среди слухов и апокрифов");
            canon = false;
        }

        Note.Info info = new Note.Info(name, file, type, canon, f.text("кратко"), f.texts("aliases"), body);
        return new Result.Parsed(build(type, info, f));
    }

    /** Поля конкретного типа. Какие обязательны — см. docs/note-format.md. */
    private static Note build(NoteType type, Note.Info info, Fields f) {
        return switch (type) {
            case EVENT -> {
                Integer year = f.requiredInteger("год", "событие не попадёт на линию времени");
                Integer yearEnd = f.integer("год_конец");
                if (year != null && yearEnd != null && yearEnd < year) {
                    f.warn("«год_конец: " + yearEnd + "» раньше, чем «год: " + year + "»");
                    yearEnd = null;
                }
                Importance importance = f.choice("важность", Importance.class, true);
                yield new Note.Event(info, f.requiredLink("эпоха"), year, yearEnd,
                        f.choice("сезон", Season.class, false), f.integer("порядок"),
                        f.link("место"), f.links("участники"), f.links("роды"), f.link("сессия"),
                        f.text("мастер"), f.texts("игроки"),
                        importance != null ? importance : Importance.MINOR);
            }
            case CHARACTER -> {
                f.requirePresent("раса");
                f.requirePresent("род");
                PlayedBy playedBy = f.choice("играет", PlayedBy.class, true);
                String player = f.text("игрок");
                if (playedBy == PlayedBy.PLAYER && player == null) {
                    f.warn("«играет: игрок», но не указан ник в поле «игрок»");
                }
                yield new Note.Character(info, f.link("раса"), f.link("род"), f.requiredLink("эпоха"),
                        f.integer("появился"), f.integer("ушёл"), f.text("сфера"), playedBy, player,
                        optionalYesNo(f, "ключевой"));
            }
            case CLAN -> {
                List<Note.Relation> relations = new ArrayList<>();
                for (Fields r : f.objects("связи")) {
                    WikiLink other = r.requiredLink("род");
                    RelationKind kind = r.choice("вид", RelationKind.class, true);
                    Integer from = r.requiredInteger("с", "связь не появится на линии времени");
                    if (other != null && kind != null) {
                        relations.add(new Note.Relation(other, kind, from, r.integer("по"), r.link("событие")));
                    }
                }
                yield new Note.Clan(info, f.requiredLink("раса"),
                        f.requiredInteger("основан", "дорожка рода не появится на линии времени"),
                        f.integer("угас"), f.link("основатель"), f.link("ветвь_от"), relations, f.text("цвет"));
            }
            case RACE -> new Note.Race(info, f.integer("появились"), f.link("создатель"), f.link("родина"));
            case PLACE -> new Note.Place(info, f.text("вид"), f.link("входит_в"), f.integer("появилось"));
            case EPOCH -> new Note.Epoch(info, f.requiredInteger("порядок", null),
                    f.requiredInteger("начало", "эпоха не появится на линии времени"),
                    f.integer("конец"), f.text("стиль"), f.text("цвет"));
            case SESSION -> new Note.Session(info, f.text("дата"), f.text("мастер"), f.texts("игроки"),
                    f.links("персонажи"), f.link("эпоха"), f.integer("год"));
            case CREATION -> new Note.Creation(info, f.choice("вид", CreationKind.class, true),
                    f.requiredText("автор"), f.link("от_лица"), f.link("эпоха"), f.integer("год"),
                    f.link("роман"), f.integer("глава"));
            case NOW -> new Note.Now(info, f.requiredLink("эпоха"), f.requiredInteger("год", null));
        };
    }

    /** Необязательное да/нет: нет поля или пусто → {@code false}. */
    private static boolean optionalYesNo(Fields f, String key) {
        if (f.text(key) == null) {
            return false;
        }
        return Boolean.TRUE.equals(f.yesNo(key));
    }

    static String nameOf(String file) {
        String base = file.substring(file.lastIndexOf('/') + 1);
        return base.endsWith(".md") ? base.substring(0, base.length() - 3) : base;
    }

    /** Убираем BOM и виндовые переводы строк, чтобы дальше работать только с «\n». */
    private static String normalize(String text) {
        if (text.startsWith("﻿")) {
            text = text.substring(1);
        }
        return text.replace("\r\n", "\n").replace('\r', '\n');
    }

    private static String firstLine(String s) {
        if (s == null) {
            return "непонятная ошибка";
        }
        int nl = s.indexOf('\n');
        return nl < 0 ? s : s.substring(0, nl);
    }
}
