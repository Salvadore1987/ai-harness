#!/bin/sh
# Fake claude for the tests: after the n-th line on stdin prints $FAKE_CLAUDE_DIR/<n>.jsonl, with
# __REQ__ replaced by the request_id of that line, then <n>.stderr to stderr, and exits with the
# code in <n>.exit if that file exists. Records its arguments, environment and stdin.
dir="$FAKE_CLAUDE_DIR"
{ echo "---"; printf '%s\n' "$@"; } >> "$dir/args"
env > "$dir/env"
pwd > "$dir/cwd"
if [ "$1" = "--version" ]; then
  echo "2.1.353 (Claude Code)"
  exit 0
fi
n=0
while IFS= read -r line; do
  n=$((n + 1))
  printf '%s\n' "$line" >> "$dir/stdin"
  req=$(printf '%s' "$line" | sed -n 's/.*"request_id": *"\([^"]*\)".*/\1/p')
  if [ -f "$dir/$n.jsonl" ]; then
    sed "s/__REQ__/$req/g" "$dir/$n.jsonl"
  fi
  if [ -f "$dir/$n.stderr" ]; then
    cat "$dir/$n.stderr" >&2
  fi
  if [ -f "$dir/$n.exit" ]; then
    exit "$(cat "$dir/$n.exit")"
  fi
done
