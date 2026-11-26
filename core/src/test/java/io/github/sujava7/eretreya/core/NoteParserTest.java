package io.github.sujava7.eretreya.core;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.Test;

class NoteParserTest {

    private final List<BuildWarning> warnings = new ArrayList<>();

    private NoteParser.Result parse(String file, String text) {
        return NoteParser.parse(file, text, warnings);
    }

    @Test
    void разбираетСобытие() {
        var result = parse("Летопись/Пробуждение Отца.md", """
                ---
                тип: событие
                эпоха: "[[Эпоха Сотворения]]"
                год: 0
                сезон: весна
                участники:
                  - "[[Отец]]"
                  - "[[Волариус|сын]]"
                важность: великое
                канон: да
                скрыто: нет
                кратко: Точка осознала себя
                ---

                # Пробуждение Отца
                Текст.
                """);

        assertThat(warnings).isEmpty();
        assertThat(result).isInstanceOf(NoteParser.Result.Parsed.class);
        var event = (Note.Event) ((NoteParser.Result.Parsed) result).note();
        assertThat(event.name()).isEqualTo("Пробуждение Отца");
        assertThat(event.year()).isZero();
        assertThat(event.season()).isEqualTo(Season.SPRING);
        assertThat(event.importance()).isEqualTo(Importance.GREAT);
        assertThat(event.epoch().target()).isEqualTo("Эпоха Сотворения");
        assertThat(event.participants()).extracting(WikiLink::target).containsExactly("Отец", "Волариус");
        assertThat(event.participants().get(1).text()).isEqualTo("сын");
        assertThat(event.canon()).isTrue();
        assertThat(event.info().summary()).isEqualTo("Точка осознала себя");
        assertThat(event.info().body()).contains("Текст.");
    }

    @Test
    void скрытаяЗаметкаНеРазбираетсяИНеДаётПредупреждений() {
        // Даже с ошибками в полях: про тайны в публичном журнале сборки ни слова
        var result = parse("Персонажи/Тайный брат.md", """
                ---
                тип: персонаж
                важность: огромная
                скрыто: да
                aliases: [Восьмой]
                ---
                Секрет.
                """);

        assertThat(result).isEqualTo(new NoteParser.Result.Hidden("Тайный брат", List.of("Восьмой")));
        assertThat(warnings).isEmpty();
    }

    @Test
    void безПоляСкрытоЗаметкаСчитаетсяСкрытой() {
        var result = parse("Места/Целест.md", """
                ---
                тип: место
                канон: да
                ---
                """);

        assertThat(result).isInstanceOf(NoteParser.Result.Hidden.class);
        assertThat(warnings).extracting(BuildWarning::message)
                .anyMatch(m -> m.contains("«скрыто»"));
    }

    @Test
    void ссылкаБезКавычекПонятаИПредупреждение() {
        var result = parse("Места/Ров-озеро.md", """
                ---
                тип: место
                входит_в: [[Целест]]
                канон: да
                скрыто: нет
                ---
                """);

        var place = (Note.Place) ((NoteParser.Result.Parsed) result).note();
        assertThat(place.partOf().target()).isEqualTo("Целест");
        assertThat(warnings).singleElement().satisfies(w -> {
            assertThat(w.file()).isEqualTo("Места/Ров-озеро.md");
            assertThat(w.message()).contains("кавычки");
        });
    }

    @Test
    void ошибкиВПоляхНеРоняютРазбор() {
        var result = parse("Летопись/Что-то.md", """
                ---
                тип: событие
                год: четырнадцать
                важность: огромное
                канон: да
                скрыто: нет
                ---
                """);

        var event = (Note.Event) ((NoteParser.Result.Parsed) result).note();
        assertThat(event.year()).isNull();
        assertThat(event.importance()).isEqualTo(Importance.MINOR);
        assertThat(warnings).extracting(BuildWarning::message).containsExactlyInAnyOrder(
                "«год: четырнадцать» — здесь нужно целое число",
                "«важность: огромное» — допустимо: малое, важное, великое",
                "нет поля «эпоха»");
    }

    @Test
    void безПолейЗаметкаПропускается() {
        assertThat(parse("Летопись/Черновик.md", "Просто текст")).isInstanceOf(NoteParser.Result.Failed.class);
        assertThat(warnings).hasSize(1);
    }

    @Test
    void связиРода() {
        var result = parse("Расы и роды/Род Света.md", """
                ---
                тип: род
                раса: "[[Аасимары]]"
                основан: 3
                связи:
                  - род: "[[Род Тени]]"
                    вид: вражда
                    с: 40
                  - род: "[[Род Воды]]"
                    вид: дружба
                    с: 50
                канон: да
                скрыто: нет
                ---
                """);

        var clan = (Note.Clan) ((NoteParser.Result.Parsed) result).note();
        assertThat(clan.relations()).singleElement().satisfies(r -> {
            assertThat(r.clan().target()).isEqualTo("Род Тени");
            assertThat(r.kind()).isEqualTo(RelationKind.ENMITY);
            assertThat(r.from()).isEqualTo(40);
            assertThat(r.to()).isNull();
        });
        assertThat(warnings).extracting(BuildWarning::message)
                .containsExactly("«связи[2].вид: дружба» — допустимо: союз, брак, вражда, конфликт");
    }
}
