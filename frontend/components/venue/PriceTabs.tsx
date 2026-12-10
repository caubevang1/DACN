"use client";

import { useState } from "react";
import { PillGroup } from "@/components/common/PillGroup";

type Group = {
  id: number;
  name: string;
  capacity: string;
  rows: { key: number; when: string; price: React.ReactNode }[];
};

/** Prices of one room type at a time, picked with pills ("Phòng Thường · 2–4 người"). */
export default function PriceTabs({ groups, compact }: { groups: Group[]; compact?: boolean }) {
  const [picked, setPicked] = useState(String(groups[0]?.id ?? ""));
  const group = groups.find((g) => String(g.id) === picked) ?? groups[0];
  if (!group) return null;
  return (
    <div className="flex flex-col gap-2">
      {groups.length > 1 && (
        <PillGroup
          label="Loại phòng"
          value={String(group.id)}
          onChange={setPicked}
          size={compact ? "sm" : undefined}
          className="max-w-full flex-nowrap overflow-x-auto [scrollbar-width:none] md:flex-wrap"
          options={groups.map((g) => ({ value: String(g.id), label: compact ? g.name : `${g.name} · ${g.capacity}` }))}
        />
      )}
      {(groups.length === 1 || compact) && <p className="text-sm text-text-secondary">Sức chứa {group.capacity}</p>}
      <dl className="tabular-nums">
        {group.rows.map((r) => (
          <div key={r.key} className="flex justify-between gap-4 border-b border-divider py-3.5 text-[15px] last:border-0 max-md:py-3 max-md:text-sm">
            <dt>{r.when}</dt>
            <dd className="shrink-0 text-right">{r.price}</dd>
          </div>
        ))}
      </dl>
    </div>
  );
}
