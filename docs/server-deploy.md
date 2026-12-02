# Выкладка сервера заявок (Render + Neon)

```
игрок ── вход через GitHub, форма на sujava7.github.io ──► сервер на Render ──► база Neon (PostgreSQL)
мастер ── вход через GitHub ──────────────────────────► сервер на Render ──► новая заметка в eretreya-vault
                                                              └─► notify.yml → пересборка сайта
```

Сервер собирается из `server/Dockerfile`, сервис описан в `render.yaml`. Все секреты — только
в настройках Render (Environment), в репозитории их нет.

## 1. База в Neon

1. Зарегистрироваться на https://neon.tech (можно через GitHub).
2. **Create project**: имя `eretreya`, регион **Europe (Frankfurt)**, Postgres 17.
3. В **Connection details** выбрать формат **Java** (или JDBC). Оттуда нужны три значения:
   - `DATABASE_URL` — вида `jdbc:postgresql://ep-…eu-central-1.aws.neon.tech/neondb?sslmode=require`
   - `DATABASE_USER` — обычно `neondb_owner`
   - `DATABASE_PASSWORD` — пароль (кнопка «Show password»)

Таблицы создавать не нужно: при первом запуске сервер сам выполнит миграции Flyway.

## 2. Токен на запись в хранилище (`VAULT_TOKEN`)

https://github.com/settings/personal-access-tokens/new

- Repository access: **Only select repositories** → только `eretreya-vault`
- Permissions: **Contents → Read and write**
- Срок — 1 год

## 3. Сервис на Render

1. Зарегистрироваться на https://render.com через GitHub.
2. **New → Blueprint** → выбрать репозиторий `eretreya-chronicle`. Render прочитает `render.yaml`.
3. Render спросит значения секретов. Заполнить `DATABASE_*` и `VAULT_TOKEN`.
   `GITHUB_CLIENT_ID` и `GITHUB_CLIENT_SECRET` пока можно оставить пустыми — они будут на шаге 4.
4. **Apply**. Первая сборка — 5–8 минут. Адрес сервиса будет вида `https://eretreya-letopis.onrender.com`
   (если имя занято, Render добавит хвост — смотреть вверху страницы сервиса).
5. Проверка: `https://<адрес>/api/ping` отвечает `{"ok":true}`.

## 4. Вход через GitHub (GitHub OAuth App)

Одно приложение на всех: игроки входят на сайте (чтобы присылать заявки и видеть «Мои заявки»),
мастера — ещё и на модерацию. Мастер или нет — решает список `MASTERS`.

https://github.com/settings/applications/new

- **Application name:** `Летопись Эретреи — модерация`
- **Homepage URL:** `https://sujava7.github.io/eretreya-chronicle/`
- **Authorization callback URL:** `https://<адрес Render>/login/oauth2/code/github`

**Register application** → скопировать **Client ID**, нажать **Generate a new client secret** и скопировать его.
На Render: сервис → **Environment** → вписать `GITHUB_CLIENT_ID` и `GITHUB_CLIENT_SECRET` → **Save changes**
(Render перезапустит сервер).

## 5. Подключить форму на сайте

Адрес сервера — в переменную репозитория `SERVER_URL` (не секрет, адрес и так виден в браузере):

```powershell
gh variable set SERVER_URL -R SUJAVA7/eretreya-chronicle --body "https://<адрес Render>"
```

И пересобрать сайт: Actions → «Сборка и выкладка летописи» → Run workflow.

## Пропуска игроков (`TOKEN_SECRET`)

После входа через GitHub сайт получает от сервера пропуск (JWT) на 30 дней и хранит его в браузере.
Пропуска подписаны ключом `TOKEN_SECRET`. Его генерирует сам Render (`generateValue` в `render.yaml`),
вписывать руками не нужно. Если в Environment его нет — добавить вручную: **Add Environment Variable** →
`TOKEN_SECRET` → кнопка **Generate**.

Без ключа сервер берёт случайный при каждом запуске, и игрокам пришлось бы входить заново после каждого сна
сервера. Сменить ключ = разлогинить всех игроков (например, если ключ утёк).

## Мастера

Список логинов GitHub — переменная `MASTERS` на Render (через запятую, регистр не важен).
Новый мастер: дописать логин → Save changes.

## Бесплатный тариф

- Render засыпает после 15 минут без запросов и просыпается 30–60 секунд — форма на сайте будит его заранее.
- Neon «усыпляет» базу через 5 минут простоя и будит при первом запросе — это пара секунд.
- Токен `VAULT_TOKEN` и секрет OAuth App живут до года: GitHub пришлёт письмо перед окончанием.
