# Выкладка летописи на GitHub Pages

## Как это устроено

```
eretreya-vault (приватный)                     eretreya-chronicle (публичный)
  мастер пушит заметку                            .github/workflows/pages.yml
        │                                           1. скачать код
        ▼                                           2. скачать хранилище (VAULT_READ_TOKEN)
  .github/workflows/notify.yml  ──запуск──►         3. ./mvnw package (сборка + тесты)
  (CHRONICLE_DISPATCH_TOKEN)                        4. генератор: vault → site
                                                    5. выкладка site на GitHub Pages
```

Сайт: `https://sujava7.github.io/eretreya-chronicle/`.

Сборка запускается сама при пуше в любой из двух репозиториев и вручную — кнопкой
**Actions → Сборка и выкладка летописи → Run workflow**.

## Токены

Оба — **fine-grained personal access tokens** (GitHub → Settings → Developer settings →
Personal access tokens → Fine-grained tokens → Generate new token). У каждого — минимум прав.

| Секрет | Где лежит | Доступ к репозиториям | Права |
|---|---|---|---|
| `VAULT_READ_TOKEN` | eretreya-chronicle | только `eretreya-vault` | Contents: **Read-only** |
| `CHRONICLE_DISPATCH_TOKEN` | eretreya-vault | только `eretreya-chronicle` | Actions: **Read and write** |

- Срок действия — до года. За неделю до конца GitHub пришлёт письмо; тогда создать новый токен
  с теми же правами и заменить секрет (шаг 4 ниже).
- Токены не хранятся в репозитории — только в секретах GitHub. Сами значения не видит никто,
  даже в журналах сборки (GitHub заменяет их на `***`).

## Первая выкладка (один раз)

1. Поставить GitHub CLI и войти:
   ```powershell
   winget install GitHub.cli
   gh auth login
   ```
2. Создать репозитории и включить Pages (это делает Claude по согласованию):
   ```powershell
   gh repo create eretreya-chronicle --public
   gh repo create eretreya-vault --private
   gh api -X POST repos/SUJAVA7/eretreya-chronicle/pages -f build_type=workflow
   ```
3. Создать два токена по таблице выше.
4. Положить токены в секреты. Команда спросит значение — вставить токен и нажать Enter:
   ```powershell
   gh secret set VAULT_READ_TOKEN -R SUJAVA7/eretreya-chronicle
   gh secret set CHRONICLE_DISPATCH_TOKEN -R SUJAVA7/eretreya-vault
   ```
5. Запушить сначала хранилище, потом код. Первая сборка запустится сама.

## Если сборка упала

- **Не скачалось хранилище** (`Repository not found`): токен `VAULT_READ_TOKEN` истёк или у него нет
  доступа к `eretreya-vault`.
- **Хранилище не запускает сборку** (в `notify` ошибка 403/404): истёк `CHRONICLE_DISPATCH_TOKEN`
  или у него нет права Actions: Read and write на `eretreya-chronicle`.
- **Упали тесты**: смотреть шаг «Сборка и тесты» — там имя теста и что пошло не так.
- **Предупреждения о заметках** сборку не роняют; список — в шаге «Сборка сайта из хранилища».
