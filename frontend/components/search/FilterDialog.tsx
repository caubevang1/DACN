"use client";

import { ChevronDown, ChevronUp, Minus, Plus } from "lucide-react";
import { useEffect, useRef, useState } from "react";
import { DatePicker } from "@/components/common/DatePicker";
import { BARE_INPUT, FieldCell, FieldGroup, FieldRow } from "@/components/common/FieldGroup";
import { PillGroup } from "@/components/common/PillGroup";
import { ResponsiveDialog } from "@/components/common/ResponsiveDialog";
import { Button } from "@/components/ui/button";
import { Slider } from "@/components/ui/slider";
import { Switch } from "@/components/ui/switch";
import { Toggle } from "@/components/ui/toggle";
import {
  EMPTY_DRAFT,
  HALF_HOURS,
  SORT_LABEL,
  dateLabel,
  draftFromParams,
  hasPoint,
  paramsFromDraft,
  type Draft,
  type Sort,
} from "@/lib/search/params";
import { useVenuesRequest } from "@/lib/search/useVenuesRequest";
import { hanoiToday } from "@/lib/types/booking";
import type { WardCount } from "@/lib/types/venue";
import { cn } from "@/lib/utils";

/** Part of the filters the dialog can open at. */
export type FilterSection = "people";

type Props = {
  open: boolean;
  onOpenChange: (open: boolean) => void;
  /** section to scroll to when opened from a chip on the map */
  section?: FilterSection;
  params: URLSearchParams;
  wards: WardCount[];
  /** lowest hourly prices of the venues found so far, for the price chart */
  prices: number[];
  onApply: (next: URLSearchParams) => void;
};

/** Price range of the slider, thousands of VND; the top means "no upper limit". */
const PRICE_MAX = 300;
const PRICE_STEP = 10;
const SHOWN_WARDS = 6;

/** The full filters (720px dialog, sheet on mobile). Changes apply on "Hiện N quán". */
export default function FilterDialog({ open, onOpenChange, section, params, wards, prices, onApply }: Props) {
  const [draft, setDraft] = useState<Draft>(() => draftFromParams(params));
  const [allWards, setAllWards] = useState(false);
  const preview = usePreviewTotal(open ? paramsFromDraft(params, draft).toString() : null);
  const sections = useRef<Partial<Record<FilterSection, HTMLElement | null>>>({});
  const set = <K extends keyof Draft>(key: K, value: Draft[K]) => setDraft((d) => ({ ...d, [key]: value }));

  // every opening starts from the current search
  const [openedWith, setOpenedWith] = useState<string | null>(null);
  if (open && openedWith !== params.toString()) {
    setOpenedWith(params.toString());
    setDraft(draftFromParams(params));
    setAllWards(false);
  }
  if (!open && openedWith !== null) setOpenedWith(null);

  useEffect(() => {
    if (open && section) requestAnimationFrame(() => sections.current[section]?.scrollIntoView({ block: "start" }));
  }, [open, section]);

  function apply() {
    onApply(paramsFromDraft(params, draft));
    onOpenChange(false);
  }

  const today = hanoiToday();
  const min = draft.minPrice ? Math.min(Number(draft.minPrice), PRICE_MAX) : 0;
  const max = draft.maxPrice ? Math.min(Number(draft.maxPrice), PRICE_MAX) : PRICE_MAX;
  // a chosen ward is always shown, also when the list is collapsed
  const names = wards.map((w) => w.ward);
  const listed = allWards ? names : names.slice(0, SHOWN_WARDS);
  const wardList = [...listed, ...draft.wards.filter((w) => !listed.includes(w))];
  const hiddenWards = names.filter((w) => !wardList.includes(w)).length;
  const toggleWard = (ward: string, on: boolean) =>
    setDraft((d) => ({ ...d, wards: on ? [...d.wards, ward] : d.wards.filter((w) => w !== ward) }));

  return (
    <ResponsiveDialog
      open={open}
      onOpenChange={onOpenChange}
      title="Bộ lọc"
      className="sm:max-w-[720px]"
      footer={
        <>
          <Button variant="link" className="px-0" onClick={() => setDraft({ ...EMPTY_DRAFT })}>
            Xóa tất cả
          </Button>
          <Button size="lg" onClick={apply}>
            {preview == null ? (
              "Xem kết quả"
            ) : (
              <>
                Hiện <span className="tabular-nums">{preview}</span> quán
              </>
            )}
          </Button>
        </>
      }
    >
      <div className="-my-5 flex flex-col divide-y divide-divider">
        <Section title="Phường">
          <div className="flex flex-wrap gap-2" role="group" aria-label="Phường">
            {wardList.map((w) => (
              <Toggle
                key={w}
                variant="pill"
                size="pill"
                pressed={draft.wards.includes(w)}
                onPressedChange={(on) => toggleWard(w, on)}
                className="text-sm font-normal"
              >
                {w}
              </Toggle>
            ))}
          </div>
          {(allWards ? names.length > SHOWN_WARDS : hiddenWards > 0) && (
            <Button
              variant="link"
              className="h-auto self-start px-0"
              aria-expanded={allWards}
              onClick={() => setAllWards((all) => !all)}
            >
              {allWards ? <ChevronUp aria-hidden /> : <ChevronDown aria-hidden />}
              {allWards ? "Thu gọn" : `Xem thêm ${hiddenWards} phường`}
            </Button>
          )}
        </Section>

        <Section ref={(el) => void (sections.current.people = el)}>
          <div className="flex items-center justify-between gap-4">
            <div className="flex flex-col">
              <h3 className="text-lg font-semibold">Số người</h3>
              <p className="text-sm text-text-secondary">Chỉ hiện quán có phòng đủ chỗ</p>
            </div>
            <div className="flex items-center gap-4">
              <Stepper
                label="Bớt một người"
                disabled={draft.people == null}
                onClick={() => set("people", draft.people != null && draft.people > 1 ? draft.people - 1 : null)}
              >
                <Minus aria-hidden />
              </Stepper>
              <output aria-live="polite" aria-label="Số người" className="w-12 text-center font-semibold tabular-nums">
                {draft.people ?? <span className="text-sm font-normal text-text-secondary">Bất kỳ</span>}
              </output>
              <Stepper label="Thêm một người" disabled={(draft.people ?? 0) >= 50} onClick={() => set("people", (draft.people ?? 0) + 1)}>
                <Plus aria-hidden />
              </Stepper>
            </div>
          </div>
        </Section>

        <Section>
          <div className="flex flex-col">
            <h3 className="text-lg font-semibold">Giá mỗi giờ</h3>
            <p className="text-sm text-text-secondary">Giá phòng theo giờ, chưa gồm đồ uống</p>
          </div>
          <div>
            <PriceHistogram prices={prices} min={min} max={max} />
            <Slider
              min={0}
              max={PRICE_MAX}
              step={PRICE_STEP}
              value={[min, max]}
              minStepsBetweenThumbs={1}
              onValueChange={([lo, hi]) =>
                setDraft((d) => ({ ...d, minPrice: lo > 0 ? String(lo) : "", maxPrice: hi < PRICE_MAX ? String(hi) : "" }))
              }
              aria-label="Khoảng giá mỗi giờ"
              className="px-2.5 [&_[data-slot=slider-range]]:bg-foreground [&_[data-slot=slider-thumb]]:size-6 [&_[data-slot=slider-thumb]]:border-border-input [&_[data-slot=slider-track]]:h-0.5 [&_[data-slot=slider-track]]:bg-zinc-300"
            />
          </div>
          <div className="flex items-center gap-4">
            <PriceField label="Tối thiểu" value={draft.minPrice} placeholder="0" onChange={(v) => set("minPrice", v)} />
            <span className="text-muted-foreground">—</span>
            <PriceField label="Tối đa" value={draft.maxPrice} placeholder="Không giới hạn" onChange={(v) => set("maxPrice", v)} />
          </div>
        </Section>

        <Section title="Thời gian">
          <FieldGroup>
            <FieldRow columns="1.4fr 1fr 1fr">
              <div className="flex min-w-0 flex-col gap-0.5 px-3.5 py-2.5">
                <span id="f-date-label" className="text-[11px] leading-4 font-bold tracking-[.02em] uppercase">
                  Ngày
                </span>
                <DatePicker
                  value={draft.date}
                  onChange={(v) => set("date", v)}
                  format={(d) => (d === today ? `Hôm nay, ${dateLabel(d).replace(/^.*, /, "")}` : dateLabel(d))}
                  placeholder="Hôm nay"
                  from={today}
                  aria-label="Ngày"
                  className="h-auto rounded-none border-0 px-0 text-sm hover:border-0 focus-visible:ring-0 [&_svg]:hidden"
                />
              </div>
              <TimeCell label="Từ giờ" value={draft.from} onChange={(v) => set("from", v)} />
              <TimeCell label="Đến giờ" value={draft.to} onChange={(v) => set("to", v)} />
            </FieldRow>
          </FieldGroup>
          <p className="text-[13px] text-text-secondary">
            Chọn giờ bắt đầu và kết thúc. Khung qua nửa đêm (23:00 – 01:00) tính sang hôm sau.
          </p>
          {draft.from && draft.to && (
            <SwitchRow
              id="f-available"
              label="Chỉ quán còn phòng đặt trực tuyến"
              hint="Tắt để xem cả quán chỉ có thông tin giờ mở cửa."
              checked={draft.availableOnly}
              onChange={(v) => set("availableOnly", v)}
            />
          )}
        </Section>

        <Section title="Tiện lợi">
          <SwitchRow
            id="f-overnight"
            label="Mở qua đêm"
            hint="Có ngày đóng cửa sau nửa đêm"
            checked={draft.overnight}
            onChange={(v) => set("overnight", v)}
          />
        </Section>

        <Section title="Sắp xếp">
          <PillGroup<Sort | "relevance">
            label="Sắp xếp"
            value={draft.sort || "relevance"}
            onChange={(v) => set("sort", (v === "relevance" ? "" : v) as Sort)}
            options={(["", "distance", "price", "name"] as Sort[]).map((s) => ({
              value: s || "relevance",
              label: SORT_LABEL[s],
              disabled: s === "distance" && !hasPoint(params),
            }))}
          />
        </Section>
      </div>
    </ResponsiveDialog>
  );
}

function Section({ title, children, ref }: { title?: string; children: React.ReactNode; ref?: React.Ref<HTMLElement> }) {
  return (
    <section ref={ref} className="flex scroll-mt-4 flex-col gap-4 py-6">
      {title && <h3 className="text-lg font-semibold">{title}</h3>}
      {children}
    </section>
  );
}

function Stepper({ label, disabled, onClick, children }: { label: string; disabled: boolean; onClick: () => void; children: React.ReactNode }) {
  return (
    <button
      type="button"
      aria-label={label}
      disabled={disabled}
      onClick={onClick}
      className="flex size-8 cursor-pointer items-center justify-center rounded-full border border-border-input text-text-secondary hover:border-foreground hover:text-foreground disabled:cursor-not-allowed disabled:opacity-35 [&_svg]:size-4"
    >
      {children}
    </button>
  );
}

function PriceField({ label, value, placeholder, onChange }: { label: string; value: string; placeholder: string; onChange: (v: string) => void }) {
  const id = `f-price-${label}`;
  return (
    <FieldGroup className="flex-1">
      <FieldCell
        label={label}
        htmlFor={id}
        className="[&>span:first-child]:font-medium [&>span:first-child]:normal-case [&>span:first-child]:text-muted-foreground"
      >
        <span className="flex items-center gap-1 tabular-nums">
          <input
            id={id}
            type="number"
            inputMode="numeric"
            min={0}
            step={5}
            value={value}
            placeholder={placeholder}
            onChange={(e) => onChange(e.target.value)}
            className={cn(BARE_INPUT, "[appearance:textfield] [&::-webkit-inner-spin-button]:appearance-none")}
          />
          {value && <span className="text-text-secondary">.000đ</span>}
        </span>
      </FieldCell>
    </FieldGroup>
  );
}

function TimeCell({ label, value, onChange }: { label: string; value: string; onChange: (v: string) => void }) {
  return (
    <FieldCell label={label}>
      <select value={value} onChange={(e) => onChange(e.target.value)} className={cn(BARE_INPUT, "cursor-pointer text-sm tabular-nums")}>
        <option value="">--:--</option>
        {HALF_HOURS.map((t) => (
          <option key={t} value={t}>
            {t}
          </option>
        ))}
      </select>
    </FieldCell>
  );
}

function SwitchRow(props: {
  id: string;
  label: React.ReactNode;
  hint: string;
  checked: boolean;
  disabled?: boolean;
  onChange: (on: boolean) => void;
}) {
  return (
    <div className="flex items-center justify-between gap-4">
      <label htmlFor={props.id} className="flex cursor-pointer flex-col">
        <span>{props.label}</span>
        <span className="text-sm text-text-secondary">{props.hint}</span>
      </label>
      <Switch id={props.id} checked={props.checked} disabled={props.disabled} onCheckedChange={props.onChange} />
    </div>
  );
}

/** Bars of how many venues start at each price (20k buckets); bars inside the chosen range are purple. */
function PriceHistogram({ prices, min, max }: { prices: number[]; min: number; max: number }) {
  const buckets = PRICE_MAX / 20;
  const counts = Array.from({ length: buckets }, () => 0);
  for (const p of prices) counts[Math.min(buckets - 1, Math.floor(p / 1000 / 20))]++;
  const top = Math.max(1, ...counts);
  return (
    <div className="flex h-14 items-end gap-[3px] px-2.5" aria-hidden>
      {counts.map((c, i) => {
        const from = i * 20;
        const inside = from + 20 > min && from < max;
        return (
          <i
            key={i}
            className={cn("block flex-1 rounded-t-[2px]", inside ? "bg-primary" : "bg-zinc-300")}
            style={{ height: `${Math.max(6, (c / top) * 100)}%` }}
          />
        );
      })}
    </div>
  );
}

/** Number of venues the draft would find (debounced; null while unknown). */
function usePreviewTotal(query: string | null): number | null {
  const [result, setResult] = useState<{ query: string; total: number } | null>(null);
  const request = useVenuesRequest();
  useEffect(() => {
    if (query == null) return;
    const controller = new AbortController();
    const timer = setTimeout(() => {
      const q = new URLSearchParams(query);
      q.set("size", "1");
      request(q, controller.signal)
        .then((p) => setResult({ query, total: p.total }))
        .catch(() => {});
    }, 300);
    return () => {
      clearTimeout(timer);
      controller.abort();
    };
  }, [query, request]);
  return result && result.query === query ? result.total : null;
}
