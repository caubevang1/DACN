"use client";

import { formatDays, formatPrice } from "@/lib/venue/format";
import type { PriceDraft, RuleDraft } from "@/lib/types/pipeline";

const DAY_LABELS = ["T2", "T3", "T4", "T5", "T6", "T7", "CN"];
const cell = "rounded border border-zinc-300 bg-transparent px-2 py-1 text-sm disabled:border-transparent dark:border-zinc-700";

type Diff = { kind: "same" } | { kind: "new" } | { kind: "price"; before: number };

/** Compares a price rule with the current list: unchanged, new, or price changed. */
function diffRule(rule: RuleDraft, current: PriceDraft | null): Diff {
  if (!current) return { kind: "new" };
  const key = (r: RuleDraft) => `${r.roomType.trim().toLowerCase()}|${[...r.days].sort().join(",")}|${r.start}|${r.end}`;
  const match = current.rules.find((r) => key(r) === key(rule));
  if (!match) return { kind: "new" };
  return match.pricePerHour === rule.pricePerHour ? { kind: "same" } : { kind: "price", before: match.pricePerHour ?? 0 };
}

/** Editable proposed price list, highlighting differences from the current one. */
export default function PriceDraftEditor({
  draft,
  current,
  editable,
  onChange,
}: {
  draft: PriceDraft;
  current: PriceDraft | null;
  editable: boolean;
  onChange: (d: PriceDraft) => void;
}) {
  const setRule = (i: number, patch: Partial<RuleDraft>) =>
    onChange({ ...draft, rules: draft.rules.map((r, j) => (j === i ? { ...r, ...patch } : r)) });
  const removed = current?.rules.filter(
    (c) => !draft.rules.some((r) => r.roomType.trim().toLowerCase() === c.roomType.trim().toLowerCase() && r.start === c.start && r.end === c.end && [...r.days].sort().join() === [...c.days].sort().join()),
  );

  return (
    <div className="flex flex-col gap-4">
      <div>
        <h3 className="mb-2 text-sm font-semibold">Loại phòng</h3>
        <table className="w-full text-sm">
          <thead className="text-left text-xs text-zinc-500">
            <tr>
              <th className="py-1 font-medium">Tên</th>
              <th className="py-1 font-medium">Tối thiểu</th>
              <th className="py-1 font-medium">Tối đa (người)</th>
              <th />
            </tr>
          </thead>
          <tbody>
            {draft.roomTypes.map((rt, i) => {
              const known = current?.roomTypes.some((c) => c.name.trim().toLowerCase() === rt.name.trim().toLowerCase());
              const set = (patch: Partial<typeof rt>) =>
                onChange({ ...draft, roomTypes: draft.roomTypes.map((x, j) => (j === i ? { ...x, ...patch } : x)) });
              return (
                <tr key={i}>
                  <td className="py-1 pr-2">
                    <input className={`${cell} w-full`} value={rt.name} disabled={!editable} onChange={(e) => set({ name: e.target.value })} aria-label="Tên loại phòng" />
                  </td>
                  <td className="py-1 pr-2">
                    <input className={`${cell} w-20`} type="number" min={1} value={rt.minCapacity ?? ""} disabled={!editable} onChange={(e) => set({ minCapacity: numberOrNull(e.target.value) })} aria-label="Số người tối thiểu" />
                  </td>
                  <td className="py-1 pr-2">
                    <input className={`${cell} w-20`} type="number" min={1} value={rt.maxCapacity ?? ""} disabled={!editable} onChange={(e) => set({ maxCapacity: numberOrNull(e.target.value) })} aria-label="Số người tối đa" />
                  </td>
                  <td className="py-1 text-xs">
                    {!known && <span className="rounded bg-emerald-100 px-1.5 py-0.5 text-emerald-800 dark:bg-emerald-950 dark:text-emerald-300">mới</span>}
                    {editable && (
                      <button type="button" className="ml-2 text-zinc-500 underline" onClick={() => onChange({ ...draft, roomTypes: draft.roomTypes.filter((_, j) => j !== i) })}>
                        Xóa
                      </button>
                    )}
                  </td>
                </tr>
              );
            })}
          </tbody>
        </table>
        {editable && (
          <button type="button" className="mt-1 text-sm underline" onClick={() => onChange({ ...draft, roomTypes: [...draft.roomTypes, { name: "", minCapacity: null, maxCapacity: null }] })}>
            + Thêm loại phòng
          </button>
        )}
      </div>

      <div>
        <h3 className="mb-2 text-sm font-semibold">Khung giá</h3>
        <div className="overflow-x-auto">
          <table className="w-full text-sm">
            <thead className="text-left text-xs text-zinc-500">
              <tr>
                <th className="py-1 font-medium">Loại phòng</th>
                <th className="py-1 font-medium">Ngày</th>
                <th className="py-1 font-medium">Từ</th>
                <th className="py-1 font-medium">Đến</th>
                <th className="py-1 font-medium">Giá/giờ</th>
                <th />
              </tr>
            </thead>
            <tbody>
              {draft.rules.map((r, i) => {
                const d = diffRule(r, current);
                const tone = d.kind === "new" ? "bg-emerald-50 dark:bg-emerald-950/40" : d.kind === "price" ? "bg-amber-50 dark:bg-amber-950/40" : "";
                return (
                  <tr key={i} className={tone}>
                    <td className="py-1 pr-2">
                      <input className={`${cell} w-32`} list="room-type-names" value={r.roomType} disabled={!editable} onChange={(e) => setRule(i, { roomType: e.target.value })} aria-label="Loại phòng" />
                    </td>
                    <td className="py-1 pr-2">
                      {editable ? (
                        <div className="flex gap-0.5" role="group" aria-label="Ngày áp dụng">
                          {DAY_LABELS.map((label, k) => {
                            const day = k + 1;
                            const on = r.days.includes(day);
                            return (
                              <button
                                key={day}
                                type="button"
                                aria-pressed={on}
                                onClick={() => setRule(i, { days: on ? r.days.filter((x) => x !== day) : [...r.days, day].sort((a, b) => a - b) })}
                                className={`w-7 rounded py-0.5 text-xs ${on ? "bg-zinc-900 text-white dark:bg-zinc-100 dark:text-zinc-900" : "border border-zinc-300 text-zinc-500 dark:border-zinc-700"}`}
                              >
                                {label}
                              </button>
                            );
                          })}
                        </div>
                      ) : (
                        formatDays(r.days)
                      )}
                    </td>
                    <td className="py-1 pr-2">
                      <input className={`${cell} w-20`} value={r.start} disabled={!editable} onChange={(e) => setRule(i, { start: e.target.value })} placeholder="09:00" aria-label="Giờ bắt đầu" />
                    </td>
                    <td className="py-1 pr-2">
                      <input className={`${cell} w-20`} value={r.end} disabled={!editable} onChange={(e) => setRule(i, { end: e.target.value })} placeholder="23:00" aria-label="Giờ kết thúc" />
                    </td>
                    <td className="py-1 pr-2 whitespace-nowrap">
                      <input
                        className={`${cell} w-24`}
                        type="number"
                        step={1000}
                        min={0}
                        value={r.pricePerHour ?? ""}
                        disabled={!editable}
                        onChange={(e) => setRule(i, { pricePerHour: numberOrNull(e.target.value), unitGuessed: false })}
                        aria-label="Giá mỗi giờ (đồng)"
                      />
                      {d.kind === "price" && <span className="ml-1 text-xs text-zinc-500 line-through">{formatPrice(d.before)}</span>}
                      {r.unitGuessed && (
                        <span className="ml-1 text-xs text-amber-700" title="Ảnh chỉ ghi số, hệ thống đoán đơn vị nghìn đồng">
                          đoán đơn vị
                        </span>
                      )}
                    </td>
                    <td className="py-1 text-xs">
                      {d.kind === "new" && <span className="text-emerald-700 dark:text-emerald-400">mới</span>}
                      {editable && (
                        <button type="button" className="ml-2 text-zinc-500 underline" onClick={() => onChange({ ...draft, rules: draft.rules.filter((_, j) => j !== i) })}>
                          Xóa
                        </button>
                      )}
                    </td>
                  </tr>
                );
              })}
            </tbody>
          </table>
          <datalist id="room-type-names">
            {draft.roomTypes.map((rt, i) => (
              <option key={i} value={rt.name} />
            ))}
          </datalist>
        </div>
        {editable && (
          <button
            type="button"
            className="mt-1 text-sm underline"
            onClick={() =>
              onChange({
                ...draft,
                rules: [...draft.rules, { roomType: draft.roomTypes[0]?.name ?? "", days: [1, 2, 3, 4, 5, 6, 7], start: "09:00", end: "23:00", pricePerHour: null, unitGuessed: false }],
              })
            }
          >
            + Thêm khung giá
          </button>
        )}
      </div>

      {removed && removed.length > 0 && (
        <div className="rounded-lg border border-zinc-200 p-3 text-sm dark:border-zinc-800">
          <p className="mb-1 font-medium">Khung đang có sẽ bị thay (không còn trong đề xuất):</p>
          <ul className="list-inside list-disc text-zinc-500">
            {removed.map((r, i) => (
              <li key={i} className="line-through">
                {r.roomType} · {formatDays(r.days)} · {r.start} – {r.end} · {r.pricePerHour != null ? formatPrice(r.pricePerHour) : "?"}
              </li>
            ))}
          </ul>
        </div>
      )}

      <label className="flex flex-col gap-1.5 text-sm">
        <span className="font-semibold">Áp dụng từ</span>
        <input
          type="date"
          className={`${cell} w-44`}
          value={draft.effectiveFrom ?? ""}
          disabled={!editable}
          onChange={(e) => onChange({ ...draft, effectiveFrom: e.target.value || null })}
        />
        <span className="text-xs text-zinc-500">Bỏ trống: lấy ngày đăng của nguồn.</span>
      </label>
      {draft.notes && (
        <p className="text-sm text-zinc-600 dark:text-zinc-400">
          <span className="font-semibold">Ghi chú từ ảnh:</span> {draft.notes}
        </p>
      )}
    </div>
  );
}

function numberOrNull(v: string): number | null {
  return v.trim() === "" || Number.isNaN(Number(v)) ? null : Number(v);
}
