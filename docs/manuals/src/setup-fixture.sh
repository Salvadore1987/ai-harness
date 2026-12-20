#!/bin/zsh
# Usage: setup-fixture.sh <base-dir>  — creates <base>/calc (project), <base>/home (HARNESS_HOME),
# <base>/handbook (documents of the knowledge base) and <base>/bin/claude, the demo Claude Code CLI
set -e
BASE=$1; DOCS=${0:A:h}
rm -rf "$BASE"; mkdir -p "$BASE/bin" "$BASE/handbook" "$BASE/calc/src/main/java/demo" "$BASE/calc/src/test/java/demo" "$BASE/calc/.harness/skills/commit-message" "$BASE/home/skills/code-review" "$BASE/home/skills/explain-error"
cat > "$BASE/calc/README.md" <<'X'
# calc

Калькулятор на Java 25: библиотека `Calc` и CLI.
X
cat > "$BASE/calc/settings.gradle.kts" <<'X'
rootProject.name = "calc"
X
cat > "$BASE/calc/build.gradle.kts" <<'X'
plugins {
  application
}

java {
  toolchain { languageVersion = JavaLanguageVersion.of(25) }
}

application { mainClass = "demo.Main" }

dependencies {
  testImplementation("org.junit.jupiter:junit-jupiter:5.13.0")
}
X
cat > "$BASE/calc/src/main/java/demo/Calc.java" <<'X'
package demo;

/** Integer arithmetic. */
public final class Calc {

  public int add(int a, int b) {
    return a + b;
  }

  public int divide(int a, int b) {
    return a / b;
  }
}
X
cat > "$BASE/calc/.harness/skills/commit-message/SKILL.md" <<'X'
---
name: commit-message
description: Пишет сообщение коммита в формате Conventional Commits. Используй, когда просят сообщение коммита.
---
1. Прочитай diff.
2. Тип и область — по изменённым модулям, тема — в повелительном наклонении, до 72 символов.
3. В теле — зачем сделано изменение.
X
cat > "$BASE/home/skills/code-review/SKILL.md" <<'X'
---
name: code-review
description: Ревью изменений — ошибки, крайние случаи, читаемость. Используй, когда просят посмотреть код или diff.
---
Проверь корректность, обработку ошибок и тесты. Перечисли замечания по важности.
X
cat > "$BASE/home/skills/explain-error/SKILL.md" <<'X'
---
name: explain-error
description: Объясняет стектрейс или сообщение об ошибке и предлагает исправление.
---
Найди первопричину в стеке, объясни её простыми словами и предложи минимальное исправление.
X
cat > "$BASE/home/INIT.md" <<'X'
# Общие правила

- Отвечай по-русски.
X
cat > "$BASE/home/mcp.json" <<X
{
  "mcpServers": {
    "clock": { "command": "node", "args": ["$DOCS/clock-mcp.mjs"] }
  }
}
X
cat > "$BASE/handbook/release.md" <<'X'
# Выпуск релиза

Релиз выпускает дежурный по четвергам: обновить версию в build.gradle.kts, дописать CHANGELOG.md,
поставить тег vX.Y.Z. Сборку релиза публикует CI.

## Откат релиза

Откат: удалить тег и заново выложить предыдущую версию.
X
cat > "$BASE/handbook/onboarding.md" <<'X'
# Первый день

Попросить доступ к репозиторию, поставить JDK 25 и собрать проект командой ./gradlew build.
X
cat > "$BASE/bin/claude" <<X
#!/bin/sh
exec node "$DOCS/demo-claude.mjs" "\$@"
X
chmod +x "$BASE/bin/claude"
