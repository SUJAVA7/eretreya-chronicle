# Вековая летопись Эретреи

Сайт-летопись общей D&D-вселенной Эретреи. Мастера ведут записи в Obsidian,
Java-генератор собирает из них статический сайт для GitHub Pages.

## Модули

- `core` — модель заметки, чтение хранилища Obsidian, проверка полей с понятными предупреждениями.
- `generator` — сборка сайта: страницы заметок, перечни, лента хронологии с фильтрами и поиском.

Формат заметок: [docs/note-format.md](docs/note-format.md).

## Сборка

Нужна Java 25. Maven скачается сам (Maven Wrapper).

```sh
./mvnw package
java -jar generator/target/generator.jar ../eretreya-vault site
```

Сайт появится в папке `site/`.
