import { useCallback, useEffect, useRef, useState, type RefObject } from 'react';

/** How close to the bottom still counts as «at the bottom», px. */
const THRESHOLD = 48;

interface StickToBottom {
  scrollRef: RefObject<HTMLDivElement | null>;
  contentRef: RefObject<HTMLDivElement | null>;
  atBottom: boolean;
  scrollToBottom: () => void;
}

/**
 * Keeps a scroll container pinned to the bottom while its content grows. Scrolling up by hand
 * unpins it until the user scrolls back down or calls `scrollToBottom`.
 */
export function useStickToBottom(): StickToBottom {
  const scrollRef = useRef<HTMLDivElement | null>(null);
  const contentRef = useRef<HTMLDivElement | null>(null);
  const pinned = useRef(true);
  const [atBottom, setAtBottom] = useState(true);

  const scrollToBottom = useCallback(() => {
    const element = scrollRef.current;
    if (element !== null) {
      pinned.current = true;
      setAtBottom(true);
      element.scrollTop = element.scrollHeight;
    }
  }, []);

  useEffect(() => {
    const element = scrollRef.current;
    const content = contentRef.current;
    if (element === null || content === null) {
      return;
    }
    const onScroll = () => {
      const bottom = element.scrollHeight - element.scrollTop - element.clientHeight <= THRESHOLD;
      pinned.current = bottom;
      setAtBottom(bottom);
    };
    const observer = new ResizeObserver(() => {
      if (pinned.current) {
        element.scrollTop = element.scrollHeight;
      }
    });
    element.addEventListener('scroll', onScroll, { passive: true });
    observer.observe(content);
    observer.observe(element);
    return () => {
      element.removeEventListener('scroll', onScroll);
      observer.disconnect();
    };
  }, []);

  return { scrollRef, contentRef, atBottom, scrollToBottom };
}
