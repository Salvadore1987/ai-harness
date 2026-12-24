#!/bin/zsh
# Rebuilds docs/manuals/harness-desktop.pdf and harness-cli.pdf: records the CLI, takes the
# desktop screenshots against a scripted model, renders the HTML and prints it to PDF.
#
# Usage: docs/manuals/build.sh [--skip-app-build]
# Needs: macOS (sips), zsh, python3, Node 22+, the native harness binary and
# harness-desktop/node_modules (npm install).
set -euo pipefail

MANUALS=${0:A:h}
SRC=$MANUALS/src
ROOT=${MANUALS:h:h}
DESKTOP=$ROOT/harness-desktop
HARNESS=$ROOT/harness-bootstrap/build/native/nativeCompile/harness
export HARNESS_DOCS_WORK=${HARNESS_DOCS_WORK:-${TMPDIR:-/tmp}/harness-manuals}
WORK=$HARNESS_DOCS_WORK

step() { print -P "%F{yellow}▸%f $1"; }

[[ -x $HARNESS ]] || { print "Нет бинарника $HARNESS: ./gradlew :harness-bootstrap:nativeCompile"; exit 1; }
[[ -d $DESKTOP/node_modules ]] || { print "Нет $DESKTOP/node_modules: cd harness-desktop && npm install"; exit 1; }

rm -rf "$WORK" && mkdir -p "$WORK"/{cli,shots,build/img}
# Harness reports real paths (/private/var, not /var): mask them as such.
export HARNESS_DOCS_WORK=${WORK:A}
WORK=$HARNESS_DOCS_WORK

if [[ ${1:-} != --skip-app-build ]]; then
  step "Сборка desktop-приложения"
  (cd "$DESKTOP" && npx electron-vite build >/dev/null)
fi

step "Демо-модель"
node "$SRC/demo-ollama.mjs" > "$WORK/port.txt" &
OLLAMA_PID=$!
trap 'kill $OLLAMA_PID 2>/dev/null || true' EXIT
for _ in {1..50}; do [[ -s $WORK/port.txt ]] && break; sleep 0.1; done

step "Запись CLI"
"$SRC/setup-fixture.sh" "$WORK/cli-fx"
(
  export HARNESS_HOME=$WORK/cli-fx/home HARNESS_OLLAMA_BASE_URL=$(<"$WORK/port.txt")
  export HARNESS_MODEL=qwen3.5:27b HARNESS_PROVIDER=ollama ANTHROPIC_API_KEY= TERM=xterm-256color
  export HARNESS_MASTER_KEY_STORE=file
  scene() { local name=$1; shift; python3 "$SRC/ptyrun.py" "$WORK/cli/$name.bin" "$WORK/cli-fx/calc" "$@"; }
  printf '' | scene help "$HARNESS" --help
  printf '/init\n1\n/init status\n' | scene init "$HARNESS"
  calc_java=$WORK/cli-fx/calc/src/main/java/demo/Calc.java
  cp "$calc_java" "$WORK/Calc.java"
  printf '/mode plan\nСпланируй проверку делителя в Calc\n2\n' | scene plan "$HARNESS"
  cp "$WORK/Calc.java" "$calc_java"
  printf 'Добавь в Calc защиту от нулевого делителя и проверь сборку\n1\n1\n' | scene approve "$HARNESS"
  cp "$WORK/Calc.java" "$calc_java"
  printf '/remember Отвечай по-русски и кратко\n/remember --project Перед коммитом запускай ./gradlew build\nЗапомни, что тесты запускаются через ./gradlew test\n/memory\n/context\n' \
    | scene memory "$HARNESS"
  printf '/memory off\n/memory\n/context\n' | scene memory-off "$HARNESS"
  printf '' | scene kb-add "$HARNESS" kb add handbook "$WORK/cli-fx/handbook"
  printf '' | scene kb-index "$HARNESS" kb index handbook
  printf '/kb\nКак выпустить релиз?\n/kb search откат релиза\n' | scene kb "$HARNESS"
  printf '' | scene kb-export "$HARNESS" kb export handbook "$WORK/cli-fx/calc"
  printf '/skills\nНапиши сообщение коммита для последних изменений\n' | scene skills "$HARNESS"
  printf '/commit-message только тема, без тела\n' | scene skill-invoke "$HARNESS"
  printf '/tools mcp\nСколько времени в Москве?\n1\n' | scene mcp "$HARNESS"
  printf '' | scene providers-add "$HARNESS" providers add lmstudio --preset openai-compatible \
    --name 'LM Studio' --base-url "$HARNESS_OLLAMA_BASE_URL/v1" --model qwen3.5:27b --no-key
  printf '' | scene providers-test "$HARNESS" providers test lmstudio
  printf '' | scene providers-list "$HARNESS" providers list
  printf '' | scene workflow-list "$HARNESS" workflow list
  printf '' | scene workflow-validate "$HARNESS" workflow validate feature
  printf '1\nТест назови по схеме AAA\n' | scene workflow-run "$HARNESS" workflow run feature -y \
    -p 'Проверка делителя в Calc'
  printf '' | scene workflow-runs "$HARNESS" workflow runs
  printf '' | scene agents-list "$HARNESS" agents list
  printf '' | scene agents-validate "$HARNESS" agents validate
  printf 'Пусть java-reviewer проверит Calc.java, а researcher найдёт, где он используется\n' \
    | scene agents-run "$HARNESS"
  printf 'Создай агента test-writer: он пишет тесты по AAA\n1\n/agents\n' | scene agents-create "$HARNESS"
  printf '' | scene agents-export "$HARNESS" agents export java-reviewer --model-inherit
  printf '' | scene agents-workflow "$HARNESS" workflow run review -y -p 'Calc: ошибки и крайние случаи'
  # Claude Code: the demo claude of the fixture is found in PATH, as an installed one would be.
  export PATH=$WORK/cli-fx/bin:$PATH
  printf '\n\n' | scene claude-code-add "$HARNESS" providers add claude-code --preset claude-code --model sonnet
  printf '' | scene claude-code-turn "$HARNESS" --provider claude-code \
    -p 'Посмотри Calc.java: что может сломаться?'
)

step "Скриншоты desktop"
(cd "$DESKTOP" && E2E_HARNESS_BIN=$HARNESS npx playwright test -c playwright.docs.config.ts && rm -rf test-results)

step "Картинки"
for shot in "$WORK"/shots/*.png; do
  sips -s format jpeg -s formatOptions 85 -Z 2000 "$shot" --out "$WORK/build/img/${${shot:t}%.png}.jpg" >/dev/null
done
# Close-ups of menus and dialogs: name, height, width, top, left in pixels of the 2880×1800 shot.
crop() {
  sips -c $2 $3 --cropOffset $4 $5 "$WORK/shots/$1.png" --out "$WORK/crop.png" >/dev/null
  sips -s format jpeg -s formatOptions 88 "$WORK/crop.png" --out "$WORK/build/img/$1-crop.jpg" >/dev/null
}
crop 17-project-menu 900 1150 1 1
crop 18-session-menu 900 1150 1 1
crop 13-settings 1300 1150 250 865
crop 14-settings-memory 1300 1150 250 865
crop 15-settings-skills 1300 1150 250 865
crop 20-settings-providers 680 1150 600 865
crop 21-provider-form 1500 1150 150 865
crop 22-claude-code-form 1500 1150 150 865
crop 23-settings-knowledge 1300 1150 250 865
crop 16-export 1100 1100 350 890
crop 29-workflow-launch 1100 1100 350 890
crop 12-palette 1150 1280 180 800

step "HTML"
python3 "$SRC/desktop_doc.py"
python3 "$SRC/cli_doc.py"

step "PDF"
node "$SRC/render.cjs" "$WORK" "$MANUALS"
