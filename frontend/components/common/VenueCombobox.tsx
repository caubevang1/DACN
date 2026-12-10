"use client";

import { Search } from "lucide-react";
import { useEffect, useId, useState } from "react";
import { VenueThumb } from "@/components/common/VenueThumb";
import { Button } from "@/components/ui/button";
import { cn } from "@/lib/utils";

export type VenueOption = { id: number; name: string; detail?: string | null; badge?: React.ReactNode; disabled?: boolean };

type Props<T extends VenueOption> = {
  value: T | null;
  onChange: (v: T | null) => void;
  /** results for a query of at least 2 characters */
  search: (q: string) => Promise<T[]>;
  id?: string;
  placeholder?: string;
  disabled?: boolean;
  /** hide "Đổi quán" when the venue is fixed (e.g. came from the link) */
  locked?: boolean;
};

/** Search venues by name and pick one; the chosen venue shows as a card. Arrow keys move, Enter picks. */
export function VenueCombobox<T extends VenueOption>({
  value,
  onChange,
  search,
  id,
  placeholder = "Gõ tên quán, ví dụ lici, man mat…",
  disabled,
  locked,
}: Props<T>) {
  const listId = useId();
  const [q, setQ] = useState("");
  const [results, setResults] = useState<{ q: string; items: T[] }>({ q: "", items: [] });
  const [active, setActive] = useState(0);
  const [open, setOpen] = useState(false);

  useEffect(() => {
    const term = q.trim();
    if (term.length < 2) return;
    let cancelled = false;
    const t = setTimeout(() => {
      search(term)
        .then((items) => {
          if (cancelled) return;
          setResults({ q: term, items });
          setActive(0);
        })
        .catch(() => !cancelled && setResults({ q: term, items: [] }));
    }, 250);
    return () => {
      cancelled = true;
      clearTimeout(t);
    };
  }, [search, q]);

  if (value) {
    return (
      <div className="flex items-center gap-3 rounded-lg border bg-card p-2.5">
        <VenueThumb name={value.name} className="size-10 rounded-md text-xs" />
        <div className="flex min-w-0 flex-1 flex-col">
          <span className="truncate text-sm font-medium">{value.name}</span>
          {value.detail && <span className="truncate text-xs text-muted-foreground">{value.detail}</span>}
        </div>
        {value.badge}
        {!locked && !disabled && (
          <Button type="button" variant="ghost" size="sm" onClick={() => onChange(null)}>
            Đổi quán
          </Button>
        )}
      </div>
    );
  }

  const term = q.trim();
  const shown = open && term.length >= 2 && results.q === term ? results.items : [];
  const searched = open && term.length >= 2 && results.q === term;

  function pick(v: T | undefined) {
    if (!v || v.disabled) return;
    onChange(v);
    setQ("");
    setOpen(false);
  }

  return (
    <div className="relative">
      <div className="relative">
        <Search className="pointer-events-none absolute top-1/2 left-3 size-4 -translate-y-1/2 text-muted-foreground" aria-hidden />
        <input
          id={id}
          type="search"
          role="combobox"
          aria-expanded={shown.length > 0}
          aria-controls={listId}
          aria-autocomplete="list"
          aria-activedescendant={shown[active] ? `${listId}-${shown[active].id}` : undefined}
          value={q}
          onChange={(e) => {
            setQ(e.target.value);
            setOpen(true);
          }}
          onFocus={() => setOpen(true)}
          onBlur={() => setTimeout(() => setOpen(false), 150)}
          onKeyDown={(e) => {
            if (e.key === "ArrowDown") {
              e.preventDefault();
              setActive((a) => Math.min(a + 1, shown.length - 1));
            } else if (e.key === "ArrowUp") {
              e.preventDefault();
              setActive((a) => Math.max(a - 1, 0));
            } else if (e.key === "Enter" && shown.length > 0) {
              e.preventDefault();
              pick(shown[active]);
            } else if (e.key === "Escape") {
              setOpen(false);
            }
          }}
          placeholder={placeholder}
          disabled={disabled}
          autoComplete="off"
          className="h-11 w-full rounded-field border border-border-input bg-card pr-3 pl-9 text-sm outline-none placeholder:text-muted-foreground hover:border-foreground focus-visible:border-foreground focus-visible:ring-1 focus-visible:ring-foreground disabled:border-border-soft disabled:bg-muted"
        />
      </div>
      {searched && (
        <ul id={listId} role="listbox" className="absolute z-20 mt-1 max-h-80 w-full overflow-auto rounded-lg border bg-popover p-1 shadow-md">
          {shown.length === 0 && <li className="px-3 py-2.5 text-[13px] text-muted-foreground">Không tìm thấy quán nào.</li>}
          {shown.map((v, i) => (
            <li
              key={v.id}
              id={`${listId}-${v.id}`}
              role="option"
              aria-selected={i === active}
              aria-disabled={v.disabled || undefined}
              onMouseDown={(e) => e.preventDefault()}
              onMouseEnter={() => setActive(i)}
              onClick={() => pick(v)}
              className={cn(
                "flex cursor-pointer items-center gap-2.5 rounded-md p-2",
                i === active && "bg-accent",
                v.disabled && "cursor-not-allowed opacity-60",
              )}
            >
              <VenueThumb name={v.name} muted={v.disabled} className="size-8 rounded-md text-[11px]" />
              <span className="flex min-w-0 flex-1 flex-col">
                <span className="truncate text-sm font-medium">{v.name}</span>
                {v.detail && <span className="truncate text-xs text-muted-foreground">{v.detail}</span>}
              </span>
              {v.badge}
            </li>
          ))}
        </ul>
      )}
    </div>
  );
}
