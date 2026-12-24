#!/bin/sh
# Fake claude for WorkflowNodeIT: keeps the system prompt and the tools/list answer of the MCP
# server harness in its working directory, then ends the turn with "ok".
if [ "$1" = "--version" ]; then
  echo "2.1.353 (Claude Code)"
  exit 0
fi
while [ $# -gt 0 ]; do
  case "$1" in
    --system-prompt-file) cp "$2" system-prompt.txt ;;
    --mcp-config) config=$2 ;;
    --session-id) session=$2 ;;
  esac
  shift
done
value() {
  sed -n "s/.*\"$1\" *: *\"\([^\"]*\)\".*/\1/p" "$config"
}
while IFS= read -r line; do
  case "$line" in
    *control_request*)
      req=$(printf '%s' "$line" | sed -n 's/.*"request_id": *"\([^"]*\)".*/\1/p')
      printf '{"type":"control_response","response":{"subtype":"success","request_id":"%s","response":{"mcpServers":[{"name":"harness","status":"connected"}]}}}\n' "$req"
      ;;
    *'"type":"user"'*)
      curl -s -X POST "$(value url)" -H "Authorization: $(value Authorization)" \
        -H "Content-Type: application/json" -H "Accept: application/json, text/event-stream" \
        -d '{"jsonrpc":"2.0","id":1,"method":"tools/list"}' > tools.json
      printf '{"type":"system","subtype":"init","session_id":"%s"}\n' "$session"
      printf '{"type":"result","subtype":"success","is_error":false,"result":"ok","duration_ms":1,"total_cost_usd":0,"session_id":"%s","usage":{"input_tokens":1,"output_tokens":1,"cache_read_input_tokens":0,"cache_creation_input_tokens":0},"modelUsage":{},"terminal_reason":"completed"}\n' "$session"
      ;;
  esac
done
