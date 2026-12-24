# Руководства в PDF

| Файл | Содержание |
|---|---|
| [harness-desktop.pdf](harness-desktop.pdf) | Возможности Harness Desktop со скриншотами, включая вопросы агента, вкладку «Провайдеры», провайдера Claude Code, базу знаний, workflow (редактор, запуск и решение человека) и агентов |
| [harness-cli.pdf](harness-cli.pdf) | CLI: режимы агента, правила `INIT.md` и `/init`, память, база знаний, skills, MCP, `harness providers`, Claude Code как движок агента, `harness workflow`, `harness agents` |

Скриншоты и вывод терминала в PDF — настоящие: собранное приложение и native-бинарник
`harness`. Вместо Ollama отвечает демо-модель со сценариями (`src/demo-ollama.mjs`), поэтому
результат одинаковый при каждой сборке. Вместо Claude Code CLI — демо-`claude`
(`src/demo-claude.mjs`): он говорит на stream-json и вызывает инструменты harness через его
MCP-сервер, как настоящий.

## Пересборка

```bash
./gradlew :harness-bootstrap:nativeCompile   # бинарник harness, если код Java менялся
cd harness-desktop && npm install && cd ..   # один раз
docs/manuals/build.sh                        # оба PDF в docs/manuals/
docs/manuals/build.sh --skip-app-build       # без пересборки Electron-приложения
```

Нужны macOS (`sips` для картинок), `zsh`, `python3` и Node.js 22+. PDF печатает headless
Chromium из Playwright; если браузер этой версии не скачан, берётся любой уже скачанный или
выполните `npx playwright install chromium` в `harness-desktop`.

Сборка занимает около минуты. Промежуточные файлы — в `$TMPDIR/harness-manuals` (папка
задаётся `HARNESS_DOCS_WORK`): записи терминала `cli/`, скриншоты `shots/`, HTML и картинки
`build/`. Если что-то выглядит не так, откройте `build/*.html` в браузере.

## Как устроено

| Шаг | Файлы |
|---|---|
| Учебный проект `calc`, `HARNESS_HOME` с skills, общим `INIT.md` и MCP-сервером `clock`, workflow `feature` и `review`, агенты `java-reviewer` и `researcher`, демо-`claude` в `bin/`, папка `handbook` для базы знаний | `src/setup-fixture.sh`, `src/clock-mcp.mjs`, `src/demo-claude.mjs` |
| Демо-модель: Ollama API со сценариями (`/init`, правка файла, план, память, база знаний, skill, MCP, узлы workflow `feature`, агенты), эмбеддинги по общим словам и OpenAI-совместимый `/v1` для главы о провайдерах | `src/demo-ollama.mjs` |
| CLI: сцены REPL в псевдотерминале, ANSI → HTML | `build.sh`, `src/ptyrun.py`, `src/ansi2html.py` |
| Desktop: скриншоты через Playwright `_electron` | `harness-desktop/e2e/docs/screenshots.docs.ts`, `harness-desktop/playwright.docs.config.ts` |
| Маскировка путей: `~/projects/calc`, `~/.harness`, `~` вместо домашней папки | `src/mask-paths.js`, `src/common.py` |
| Тексты документов | `src/desktop_doc.py`, `src/cli_doc.py`, стили — `src/common.py` |
| PDF | `src/render.cjs` |

Что менять при изменениях в продукте:

- **Новый экран или пункт** — шаг в `screenshots.docs.ts` (`shot(page, 'NN-имя')`) и
  `shot("NN-имя", "подпись")` в `desktop_doc.py`. Крупный план меню или диалога — строка
  `crop` в `build.sh`.
- **Новая команда CLI** — сцена в `build.sh` (`printf 'команды\n' | scene имя …`) и
  `term("имя")` в `cli_doc.py`.
- **Модель должна ответить по-новому** — сценарий в `SCENARIOS` в `demo-ollama.mjs`: условие
  по последнему сообщению пользователя и шаги (вызовы инструментов, затем ответ).
- **Поменялись подписи в интерфейсе** — селекторы в `screenshots.docs.ts` (те же роли и имена,
  что в `e2e/app.spec.ts`).

`npm run e2e` скриншоты не снимает: у них свой конфиг и расширение `.docs.ts`.
