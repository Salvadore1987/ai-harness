import type { UserEntry } from '../../lib/chat';
import { FileChips } from './FileChips';

/** User request: a bubble on the right, text as typed, the attached files under it. */
export function UserMessage({ entry }: { entry: UserEntry }) {
  const { files = [] } = entry;
  return (
    <div className="flex flex-col items-end gap-1.5">
      <div className="max-w-[85%] rounded-xl rounded-br-md bg-active px-3.5 py-2 leading-relaxed whitespace-pre-wrap break-words text-fg select-text">
        {entry.text}
      </div>
      {files.length > 0 && (
        <div className="max-w-[85%]">
          <FileChips files={files} />
        </div>
      )}
    </div>
  );
}
