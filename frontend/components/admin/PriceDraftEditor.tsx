"use client";

import { Plus, Trash2 } from "lucide-react";
import { DatePicker } from "@/components/common/DatePicker";
import { Badge } from "@/components/ui/badge";
import { Button } from "@/components/ui/button";
import { Input } from "@/components/ui/input";
import { Select, SelectContent, SelectItem, SelectTrigger, SelectValue } from "@/components/ui/select";
import { Table, TableBody, TableCell, TableHead, TableHeader, TableRow } from "@/components/ui/table";
import { Tooltip, TooltipContent, TooltipTrigger } from "@/components/ui/tooltip";
import { formatMoney } from "@/lib/types/booking";
import type { PriceDraft, RuleDraft } from "@/lib/types/pipeline";
import { cn } from "@/lib/utils";
import { formatDate, formatDays } from "@/lib/venue/format";

const DAY_LABELS = ["T2", "T3", "T4", "T5", "T6", "T7", "CN"];

type Diff = { kind: "same" } | { kind: "new" } | { kind: "price"; before: number };

const norm = (s: string) => s.trim().toLowerCase();
const ruleKey = (r: RuleDraft) => `${norm(r.roomType)}|${[...r.days].sort().join(",")}|${r.start}|${r.end}`;

/** Compares a price rule with the current list: unchanged, new, or price changed. */
function diffRule(rule: RuleDraft, current: PriceDraft | null): Diff {
  if (!current) return { kind: "new" };
  const match = current.rules.find((r) => ruleKey(r) === ruleKey(rule));
  if (!match) return { kind: "new" };
  return match.pricePerHour === rule.pricePerHour ? { kind: "same" } : { kind: "price", before: match.pricePerHour ?? 0 };
}

type Props = {
  draft: PriceDraft;
  /** price list shown now, to highlight what changes; null if the venue has none */
  current: PriceDraft | null;
  editable: boolean;
  onChange: (d: PriceDraft) => void;
  /** hint under "Áp dụng từ" */
  effectiveHint?: string;
};

/** Editable price list (room types, then hourly rules), highlighting differences from the current one. */
export default function PriceDraftEditor({ draft, current, editable, onChange, effectiveHint = "Bỏ trống: lấy ngày đăng của nguồn." }: Props) {
  const setRule = (i: number, patch: Partial<RuleDraft>) =>
    onChange({ ...draft, rules: draft.rules.map((r, j) => (j === i ? { ...r, ...patch } : r)) });
  const removed = current?.rules.filter((c) => !draft.rules.some((r) => ruleKey(r) === ruleKey(c))) ?? [];
  const typeNames = [...new Set(draft.roomTypes.map((t) => t.name.trim()).filter(Boolean))];

  return (
    <div className="flex flex-col gap-5">
      <div className="flex flex-wrap items-end gap-x-6 gap-y-3">
        <div className="flex flex-col gap-1.5">
          <span className="text-[13px] font-medium">Áp dụng từ</span>
          {editable ? (
            <DatePicker
              value={draft.effectiveFrom ?? ""}
              onChange={(d) => onChange({ ...draft, effectiveFrom: d || null })}
              format={formatDate}
              placeholder="Chọn ngày"
              className="h-8 w-40"
              aria-label="Ngày áp dụng"
            />
          ) : (
            <span className="text-sm tabular-nums">{draft.effectiveFrom ? formatDate(draft.effectiveFrom) : "—"}</span>
          )}
        </div>
        {editable && <p className="pb-1.5 text-xs text-muted-foreground">{effectiveHint}</p>}
      </div>

      <section className="flex flex-col gap-2" aria-label="Loại phòng trong bảng giá">
        <h3 className="text-sm font-semibold">Loại phòng</h3>
        <div className="flex flex-wrap gap-2">
          {draft.roomTypes.map((rt, i) => {
            const known = current?.roomTypes.some((c) => norm(c.name) === norm(rt.name));
            const set = (patch: Partial<typeof rt>) =>
              onChange({ ...draft, roomTypes: draft.roomTypes.map((x, j) => (j === i ? { ...x, ...patch } : x)) });
            return (
              <div
                key={i}
                className={cn("flex items-center gap-1.5 rounded-lg border bg-card p-1.5", !known && "border-success-border bg-success-soft/50")}
              >
                <Input
                  className="h-8 w-32"
                  value={rt.name}
                  disabled={!editable}
                  placeholder="Tên"
                  onChange={(e) => set({ name: e.target.value })}
                  aria-label="Tên loại phòng"
                />
                <Input
                  className="h-8 w-14 tabular-nums"
                  type="number"
                  min={1}
                  value={rt.minCapacity ?? ""}
                  disabled={!editable}
                  onChange={(e) => set({ minCapacity: numberOrNull(e.target.value) })}
                  aria-label={`${rt.name || "Loại phòng"}: số người tối thiểu`}
                />
                <span className="text-muted-foreground">–</span>
                <Input
                  className="h-8 w-14 tabular-nums"
                  type="number"
                  min={1}
                  value={rt.maxCapacity ?? ""}
                  disabled={!editable}
                  onChange={(e) => set({ maxCapacity: numberOrNull(e.target.value) })}
                  aria-label={`${rt.name || "Loại phòng"}: số người tối đa`}
                />
                <span className="pr-1 text-xs text-muted-foreground">người</span>
                {!known && <Badge variant="success">Mới</Badge>}
                {editable && (
                  <Button
                    type="button"
                    variant="ghost"
                    size="icon-sm"
                    onClick={() => onChange({ ...draft, roomTypes: draft.roomTypes.filter((_, j) => j !== i) })}
                    aria-label={`Xóa loại ${rt.name || "phòng"}`}
                  >
                    <Trash2 aria-hidden />
                  </Button>
                )}
              </div>
            );
          })}
          {editable && (
            <Button
              type="button"
              variant="ghost"
              size="sm"
              className="h-11"
              onClick={() => onChange({ ...draft, roomTypes: [...draft.roomTypes, { name: "", minCapacity: null, maxCapacity: null }] })}
            >
              <Plus aria-hidden />
              Thêm loại phòng
            </Button>
          )}
        </div>
      </section>

      <section className="flex flex-col gap-2" aria-label="Khung giá">
        <h3 className="text-sm font-semibold">Khung giá</h3>
        <div className="overflow-x-auto rounded-lg border">
          <Table className="min-w-[680px]">
            <TableHeader>
              <TableRow>
                <TableHead className="w-[18%]">Loại phòng</TableHead>
                <TableHead className="w-[28%]">Ngày</TableHead>
                <TableHead className="w-[22%]">Khung giờ</TableHead>
                <TableHead className="w-[26%]">Giá mỗi giờ</TableHead>
                <TableHead className="w-[6%]">
                  <span className="sr-only">Thao tác</span>
                </TableHead>
              </TableRow>
            </TableHeader>
            <TableBody>
              {draft.rules.length === 0 && (
                <TableRow>
                  <TableCell colSpan={5} className="py-6 text-center text-[13px] text-muted-foreground">
                    Chưa có khung giá nào.
                  </TableCell>
                </TableRow>
              )}
              {draft.rules.map((r, i) => {
                const d = diffRule(r, current);
                return (
                  <TableRow key={i} className={cn(d.kind === "new" && "bg-success-soft/50", d.kind === "price" && "bg-accent/60")}>
                    <TableCell>
                      {editable ? (
                        <Select value={r.roomType || undefined} onValueChange={(v) => setRule(i, { roomType: v })}>
                          <SelectTrigger size="sm" className="w-full bg-card" aria-label="Loại phòng">
                            <SelectValue placeholder="Chọn loại" />
                          </SelectTrigger>
                          <SelectContent>
                            {[...new Set([...typeNames, r.roomType].filter(Boolean))].map((n) => (
                              <SelectItem key={n} value={n}>
                                {n}
                              </SelectItem>
                            ))}
                          </SelectContent>
                        </Select>
                      ) : (
                        <span className="font-medium">{r.roomType}</span>
                      )}
                    </TableCell>
                    <TableCell>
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
                                className={cn(
                                  "h-7 w-6 cursor-pointer rounded-sm border text-[11px] font-medium transition-colors",
                                  on ? "border-primary bg-primary text-primary-foreground" : "bg-card text-muted-foreground hover:border-violet-300",
                                )}
                              >
                                {label}
                              </button>
                            );
                          })}
                        </div>
                      ) : (
                        formatDays(r.days)
                      )}
                    </TableCell>
                    <TableCell>
                      {editable ? (
                        <div className="flex items-center gap-1">
                          <Input
                            className="h-8 w-[60px] px-2 tabular-nums"
                            value={r.start}
                            onChange={(e) => setRule(i, { start: e.target.value })}
                            placeholder="09:00"
                            inputMode="numeric"
                            aria-label="Từ giờ"
                          />
                          <span className="text-muted-foreground">–</span>
                          <Input
                            className="h-8 w-[60px] px-2 tabular-nums"
                            value={r.end}
                            onChange={(e) => setRule(i, { end: e.target.value })}
                            placeholder="23:00"
                            inputMode="numeric"
                            aria-label="Đến giờ"
                          />
                        </div>
                      ) : (
                        <span className="tabular-nums">
                          {r.start}–{r.end}
                        </span>
                      )}
                    </TableCell>
                    <TableCell>
                      <div className="flex flex-wrap items-center gap-x-2 gap-y-1">
                        {editable ? (
                          <div className="relative">
                            <Input
                              className={cn("h-8 w-[104px] pr-6 tabular-nums", d.kind === "price" && "border-violet-300")}
                              type="number"
                              step={1000}
                              min={0}
                              value={r.pricePerHour ?? ""}
                              onChange={(e) => setRule(i, { pricePerHour: numberOrNull(e.target.value), unitGuessed: false })}
                              aria-label="Giá mỗi giờ (đồng)"
                            />
                            <span className="pointer-events-none absolute inset-y-0 right-2 flex items-center text-[13px] text-muted-foreground">
                              đ
                            </span>
                          </div>
                        ) : (
                          <b className="font-semibold tabular-nums">{formatMoney(r.pricePerHour)}</b>
                        )}
                        {d.kind === "price" && (
                          <span className="text-xs text-muted-foreground tabular-nums line-through">{formatMoney(d.before)}</span>
                        )}
                        {d.kind === "new" && current && <Badge variant="success">Mới</Badge>}
                        {r.unitGuessed && (
                          <Tooltip>
                            <TooltipTrigger asChild>
                              <Badge variant="warning" tabIndex={0}>
                                Đoán đơn vị
                              </Badge>
                            </TooltipTrigger>
                            <TooltipContent>Ảnh chỉ ghi số, hệ thống đoán đơn vị nghìn đồng</TooltipContent>
                          </Tooltip>
                        )}
                      </div>
                    </TableCell>
                    <TableCell className="text-right">
                      {editable && (
                        <Button
                          type="button"
                          variant="ghost"
                          size="icon-sm"
                          onClick={() => onChange({ ...draft, rules: draft.rules.filter((_, j) => j !== i) })}
                          aria-label="Xóa dòng"
                        >
                          <Trash2 aria-hidden />
                        </Button>
                      )}
                    </TableCell>
                  </TableRow>
                );
              })}
            </TableBody>
          </Table>
        </div>
        {editable && (
          <Button
            type="button"
            variant="ghost"
            size="sm"
            className="self-start"
            onClick={() =>
              onChange({
                ...draft,
                rules: [
                  ...draft.rules,
                  { roomType: typeNames[0] ?? "", days: [1, 2, 3, 4, 5, 6, 7], start: "09:00", end: "23:00", pricePerHour: null, unitGuessed: false },
                ],
              })
            }
          >
            <Plus aria-hidden />
            Thêm khung giờ
          </Button>
        )}
      </section>

      {removed.length > 0 && (
        <div className="rounded-lg border border-dashed p-3 text-[13px]">
          <p className="mb-1 font-medium">Khung đang có sẽ bị bỏ (không còn trong bảng mới):</p>
          <ul className="flex flex-col gap-0.5 text-muted-foreground">
            {removed.map((r, i) => (
              <li key={i} className="tabular-nums line-through">
                {r.roomType} · {formatDays(r.days)} · {r.start}–{r.end} · {formatMoney(r.pricePerHour)}
              </li>
            ))}
          </ul>
        </div>
      )}

      {draft.notes && (
        <p className="text-[13px] text-zinc-600">
          <span className="font-medium text-foreground">Ghi chú từ ảnh:</span> {draft.notes}
        </p>
      )}
    </div>
  );
}

function numberOrNull(v: string): number | null {
  return v.trim() === "" || Number.isNaN(Number(v)) ? null : Number(v);
}
