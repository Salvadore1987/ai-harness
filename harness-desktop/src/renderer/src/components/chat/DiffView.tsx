import { diffLines, type DiffLineKind } from '../../lib/tools';

const LINE_CLASS: Readonly<Record<DiffLineKind, string>> = {
  meta: 'text-muted',
  hunk: 'text-ollama bg-ollama/[0.06]',
  add: 'text-ok bg-ok/[0.12]',
  del: 'text-danger bg-danger/[0.12]',
  context: 'text-fg-soft',
};

/** Unified diff with added and removed lines coloured. */
export function DiffView({ diff }: { diff: string }) {
  return (
    <pre className="thin-scroll max-h-96 overflow-auto rounded-md bg-sidebar py-1.5 font-mono text-xs leading-[1.55]">
      <code className="block min-w-max">
        {diffLines(diff).map((line, index) => (
          // Diff lines have no identity besides their position.
          <span key={index} className={`block px-3 ${LINE_CLASS[line.kind]}`}>
            {line.text === '' ? ' ' : line.text}
          </span>
        ))}
      </code>
    </pre>
  );
}
