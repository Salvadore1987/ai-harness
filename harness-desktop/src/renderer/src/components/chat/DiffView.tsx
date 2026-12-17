import { diffLines, type DiffLineKind } from '../../lib/tools';

const LINE_CLASS: Readonly<Record<DiffLineKind, string>> = {
  meta: 'text-muted',
  hunk: 'text-[#9cc4f2] bg-[#9cc4f2]/[0.06]',
  add: 'text-[#a8e0b8] bg-ok/[0.12]',
  del: 'text-[#f5b3a4] bg-danger/[0.12]',
  context: 'text-fg-soft',
};

/** Unified diff with added and removed lines coloured. */
export function DiffView({ diff }: { diff: string }) {
  return (
    <pre className="thin-scroll max-h-96 overflow-auto rounded-md bg-[#181818] py-1.5 font-mono text-[12px] leading-[1.55]">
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
