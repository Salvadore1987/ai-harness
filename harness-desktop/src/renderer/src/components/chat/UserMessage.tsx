import type { UserEntry } from '../../lib/chat';

/** User request: a bubble on the right, text as typed. */
export function UserMessage({ entry }: { entry: UserEntry }) {
  return (
    <div className="flex justify-end">
      <div className="max-w-[85%] rounded-2xl rounded-br-md bg-[#2b2b2b] px-3.5 py-2 leading-relaxed whitespace-pre-wrap break-words text-fg select-text">
        {entry.text}
      </div>
    </div>
  );
}
