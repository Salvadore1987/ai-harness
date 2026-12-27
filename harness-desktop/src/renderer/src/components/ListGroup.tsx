import type { ReactNode } from 'react';

/** Rows of a list screen in one card, under their common title. */
export function ListGroup({ title, children }: { title: string; children: ReactNode }) {
  return (
    <section aria-label={title} className="flex flex-col gap-2">
      <h2 className="text-xs font-normal text-muted">{title}</h2>
      <ul
        aria-label={title}
        className="divide-y divide-border overflow-hidden rounded-xl border border-border bg-raised"
      >
        {children}
      </ul>
    </section>
  );
}

/** The column of a list screen: centred, so the rows stay readable in a wide window. */
export function ListColumn({ children }: { children: ReactNode }) {
  return (
    <div className="thin-scroll min-h-0 flex-1 overflow-y-auto px-5 py-8">
      <div className="mx-auto flex max-w-[760px] flex-col gap-7">{children}</div>
    </div>
  );
}
