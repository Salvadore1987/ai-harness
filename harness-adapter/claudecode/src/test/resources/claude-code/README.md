# Fixtures Claude Code stream-json

Сняты в spike (шаг 2 [claude-code-plan.md](../../../../../../docs/claude-code-plan.md)) с
Claude Code 2.1.353, модель `haiku`, режим подписки, против временного MCP-сервера `harness`
с инструментами `echo` (возвращает `ECHO:<text>`), `slow` (ждёт `seconds` секунд) и `fail`
(всегда ошибка). Итоги — в [ADR-013](../../../../../../docs/adr/ADR-013-claude-code-agent-engine.md).

`<имя>.jsonl` — stdout процесса `claude`, `<имя>.stdin.jsonl` — что было записано в stdin.
Пути заменены на `/home/user`, токен — на `<token>`, email — на `user@example.com`.

Флаги всех сценариев, кроме отмеченных:

```text
claude -p --input-format stream-json --output-format stream-json --verbose
  --include-partial-messages --tools "" --strict-mcp-config --mcp-config <файл>
  --allowedTools "mcp__harness__*" --permission-mode dontAsk --system-prompt-file <файл>
  --setting-sources "" --settings '{"showThinkingSummaries":true}' --model haiku
```

| Файл | Сценарий |
|---|---|
| `multi-turn-tools` | Три хода в одном процессе (`--effort medium`): вызов `echo`; вызов `fail` (`tool_result` с `is_error`); ответ с thinking (`thinking_delta` с текстом, `signature_delta`, `system/thinking_tokens`) |
| `interrupt` | `control_request` `interrupt` посреди текста (`terminal_reason: aborted_streaming`) и посреди вызова `slow` (`aborted_tools`); третий ход в том же процессе видит прерванные |
| `sigint` | SIGINT посреди текста: `result` с `error_during_execution`, после него процесс завершается |
| `resume-compact` | `--resume <session_id из interrupt>`: ход, `/compact` (`system/compact_boundary`, `result` с пустым текстом), ход после сжатия |
| `startup-ok` | Без `--include-partial-messages`, `--system-prompt-file` и `--settings`, без сообщений: `control_request` `mcp_status` (сервер `connected`, список инструментов) и `initialize` |
| `startup-failed` | То же с неверным токеном: `mcp_status` → `failed`, `error` с HTTP 401 |
| `mcp-failed` | Без `--settings`; неверный токен и ход: `system/init` с `status: failed`, ход идёт без инструментов |
| `permission-denied` | Без `--allowedTools` и `--settings`: вызов отклонён, `result.permission_denials` |
| `api-error-model` | Без `--settings`, `--model claude-nonexistent-9`: `assistant` с `error: model_not_found`, `result` с `subtype: success`, `is_error: true`, `api_error_status: 404` |
| `chat` | Режим CHAT: без `--mcp-config`, `--allowedTools` и `--settings`, `--max-turns 1` |

Особенности, которые должен учитывать парсер:

- порядок ключей не гарантирован: в `result` поле `type` идёт не первым;
- `system/init` приходит в начале каждого хода, а не при старте процесса;
- события `system/status`, `rate_limit_event`, `system/ui_status` и неизвестные типы
  пропускаются.
