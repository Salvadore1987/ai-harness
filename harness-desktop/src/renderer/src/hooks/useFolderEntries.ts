import { useEffect, useState } from 'react';
import type { FileEntry } from '@shared/api';

interface Listing {
  key: string;
  entries: FileEntry[];
}

/**
 * Children of a project folder for `@` completion. `key` names one listing: the same key is
 * fetched once, a new one (another folder or a new mention) fetches again, so files the agent
 * has just written show up. `null` while nothing is needed or the answer has not come yet.
 */
export function useFolderEntries(
  root: string | null,
  folder: string | null,
  key: string | null,
): FileEntry[] | null {
  const [listing, setListing] = useState<Listing | null>(null);

  useEffect(() => {
    if (root === null || folder === null || key === null) {
      return;
    }
    let current = true;
    void window.harness.files
      .list({ root, path: folder })
      .catch(() => [])
      .then((entries) => {
        if (current) {
          setListing({ key, entries });
        }
      });
    return () => {
      current = false;
    };
  }, [root, folder, key]);

  return listing !== null && listing.key === key ? listing.entries : null;
}
