"use client";

import { useCallback, useMemo, useState } from "react";

export type Selection = {
  /** selected ids among the rows shown, in row order */
  selected: number[];
  all: boolean;
  some: boolean;
  has: (id: number) => boolean;
  toggle: (id: number, on: boolean) => void;
  toggleAll: (on: boolean) => void;
  clear: () => void;
};

/** Checkbox selection over the rows on screen: rows that leave the screen (other page, filter, reload) leave the selection. */
export function useSelection(visible: readonly number[]): Selection {
  const [picked, setPicked] = useState<ReadonlySet<number>>(() => new Set());
  const selected = useMemo(() => visible.filter((id) => picked.has(id)), [visible, picked]);
  const all = visible.length > 0 && selected.length === visible.length;

  const toggle = useCallback(
    (id: number, on: boolean) =>
      setPicked((p) => {
        const next = new Set(p);
        if (on) next.add(id);
        else next.delete(id);
        return next;
      }),
    [],
  );
  const toggleAll = useCallback((on: boolean) => setPicked(on ? new Set(visible) : new Set()), [visible]);
  const clear = useCallback(() => setPicked(new Set()), []);
  const has = useCallback((id: number) => selected.includes(id), [selected]);

  return { selected, all, some: selected.length > 0 && !all, has, toggle, toggleAll, clear };
}
