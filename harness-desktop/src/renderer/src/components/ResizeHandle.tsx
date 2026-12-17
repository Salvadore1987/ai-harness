import { useRef, type KeyboardEvent, type PointerEvent } from 'react';

interface ResizeHandleProps {
  /** Column the handle resizes: the left one grows to the right, the right one to the left. */
  side: 'left' | 'right';
  width: number;
  min: number;
  max: number;
  label: string;
  /** `persist` is false while dragging and true when the drag or key press ends. */
  onResize: (width: number, persist: boolean) => void;
}

const KEY_STEP = 16;

/** Vertical splitter between columns: drag with the pointer or use ←/→ when focused. */
export function ResizeHandle({ side, width, min, max, label, onResize }: ResizeHandleProps) {
  const drag = useRef<{ startX: number; startWidth: number } | null>(null);

  const widthAt = (clientX: number): number => {
    const start = drag.current;
    if (start === null) {
      return width;
    }
    const delta = clientX - start.startX;
    return side === 'left' ? start.startWidth + delta : start.startWidth - delta;
  };

  const onPointerDown = (event: PointerEvent<HTMLDivElement>) => {
    event.currentTarget.setPointerCapture(event.pointerId);
    drag.current = { startX: event.clientX, startWidth: width };
  };
  const onPointerMove = (event: PointerEvent<HTMLDivElement>) => {
    if (drag.current !== null) {
      onResize(widthAt(event.clientX), false);
    }
  };
  const onPointerUp = (event: PointerEvent<HTMLDivElement>) => {
    if (drag.current !== null) {
      onResize(widthAt(event.clientX), true);
      drag.current = null;
    }
  };
  const onKeyDown = (event: KeyboardEvent<HTMLDivElement>) => {
    const grow = side === 'left' ? 'ArrowRight' : 'ArrowLeft';
    const shrink = side === 'left' ? 'ArrowLeft' : 'ArrowRight';
    if (event.key === grow || event.key === shrink) {
      event.preventDefault();
      onResize(width + (event.key === grow ? KEY_STEP : -KEY_STEP), true);
    }
  };

  return (
    <div
      role="separator"
      aria-orientation="vertical"
      aria-label={label}
      aria-valuenow={width}
      aria-valuemin={min}
      aria-valuemax={max}
      tabIndex={0}
      onPointerDown={onPointerDown}
      onPointerMove={onPointerMove}
      onPointerUp={onPointerUp}
      onPointerCancel={onPointerUp}
      onKeyDown={onKeyDown}
      className="group relative z-10 -mx-[3px] w-[7px] flex-none cursor-col-resize outline-none"
    >
      <div className="mx-auto h-full w-px bg-border transition-colors group-hover:bg-accent/60 group-focus-visible:bg-accent" />
    </div>
  );
}
