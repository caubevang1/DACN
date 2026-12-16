"use client";

import Link from "next/link";
import { use, useEffect, useMemo, useState } from "react";
import { toast } from "sonner";
import PriceDraftEditor from "@/components/admin/PriceDraftEditor";
import { Loading } from "@/components/common/Loading";
import { Notice } from "@/components/common/Notice";
import { StatusBadge } from "@/components/common/StatusBadge";
import { VenueThumb } from "@/components/common/VenueThumb";
import { Button } from "@/components/ui/button";
import { Switch } from "@/components/ui/switch";
import { type SaveError, toSaveError } from "@/lib/api/saveError";
import { ApiError } from "@/lib/api/client";
import { useAuth } from "@/lib/auth/AuthProvider";
import type { VenueEditView } from "@/lib/types/admin";
import type { HourView, OwnerVenueData } from "@/lib/types/owner";
import type { PriceDraft } from "@/lib/types/pipeline";
import type { PriceOrigin } from "@/lib/types/venue";
import { ownerVenueStatus, priceOrigin } from "@/lib/ui/status";
import { cn } from "@/lib/utils";
import { formatDate } from "@/lib/venue/format";
import { HoursSection, hoursSummary } from "./listing/HoursSection";
import { InfoSection, type InfoValue, infoBody, infoErrors, infoSummary, infoValue } from "./listing/InfoSection";
import { RoomsSection, type RoomsValue, roomsBody, roomsSummary, roomsValue } from "./listing/RoomsSection";
import { OWNER_VENUES_CHANGED } from "./useOwnedVenues";

const EMPTY_PRICES: PriceDraft = { effectiveFrom: null, roomTypes: [], rules: [], notes: null };

type Part = "info" | "online" | "hours" | "rooms" | "prices";
const PARTS: { id: Part; label: string }[] = [
  { id: "info", label: "Thông tin quán" },
  { id: "online", label: "Nhận đặt online" },
  { id: "hours", label: "Giờ mở cửa" },
  { id: "rooms", label: "Phòng" },
  { id: "prices", label: "Bảng giá" },
];

type Draft = { info: InfoValue; online: boolean; hours: HourView[]; rooms: RoomsValue; prices: PriceDraft };

function draftOf(info: VenueEditView, data: OwnerVenueData): Draft {
  return {
    info: infoValue(info),
    online: data.onlineBooking,
    hours: data.openingHours,
    rooms: roomsValue(data.roomTypes, data.rooms),
    prices: data.priceList ?? EMPTY_PRICES,
  };
}

const same = (a: unknown, b: unknown) => JSON.stringify(a) === JSON.stringify(b);

/**
 * Listing editor of one venue: info, online booking, opening hours, rooms and price list on one page, saved together
 * in one request after one version check, so a bad part keeps every other part unsaved too.
 */
export default function OwnerVenuePanel({ params }: { params: Promise<{ id: string }> }) {
  const { id } = use(params);
  const { authRequest } = useAuth();
  const [info, setInfo] = useState<VenueEditView | null>(null);
  const [data, setData] = useState<OwnerVenueData | null>(null);
  const [draft, setDraft] = useState<Draft | null>(null);
  const [loadError, setLoadError] = useState<string | null>(null);
  const [saveError, setSaveError] = useState<(SaveError & { code?: string }) | null>(null);
  const [pending, setPending] = useState(false);
  const [reload, setReload] = useState(0);

  useEffect(() => {
    let cancelled = false;
    Promise.all([authRequest<VenueEditView>(`/owner/venues/${id}/info`), authRequest<OwnerVenueData>(`/owner/venues/${id}`)])
      .then(([i, d]) => {
        if (cancelled) return;
        setInfo(i);
        setData(d);
        setDraft(draftOf(i, d));
      })
      .catch((err) => !cancelled && setLoadError(err instanceof ApiError ? err.message : "Không tải được dữ liệu quán"));
    return () => {
      cancelled = true;
    };
  }, [authRequest, id, reload]);

  const saved = useMemo(() => (info && data ? draftOf(info, data) : null), [info, data]);
  const changed = useMemo(() => PARTS.filter((p) => saved && draft && !same(saved[p.id], draft[p.id])).map((p) => p.id), [saved, draft]);

  if (loadError) return <Notice tone="danger">{loadError}</Notice>;
  if (!info || !data || !draft || !saved) return <Loading />;

  const set = <K extends keyof Draft>(key: K, value: Draft[K]) => setDraft({ ...draft, [key]: value });
  const fieldErrors = infoErrors(saveError?.fields ?? {});
  const hourProblems = saveError && saveError.problems.length > 0 && saveError.code === "OPENING_HOURS_INVALID" ? saveError.problems : [];
  const errorPart: Part | null =
    Object.keys(fieldErrors).length > 0 ? "info" : saveError?.code === "OPENING_HOURS_INVALID" ? "hours" : saveError ? errorPartOf(saveError) : null;

  async function save() {
    if (!draft || !info || !data) return;
    setPending(true);
    setSaveError(null);
    try {
      await authRequest(`/owner/venues/${id}`, {
        method: "PUT",
        body: {
          venueVersion: data.dataVersion,
          info: changed.includes("info") ? infoBody(draft.info, info) : null,
          onlineBooking: changed.includes("online") ? draft.online : null,
          hours: changed.includes("hours") ? draft.hours : null,
          rooms: changed.includes("rooms") ? roomsBody(draft.rooms) : null,
          priceList: changed.includes("prices") ? { ...draft.prices, warnings: undefined } : null,
        },
      });
      toast.success("Đã lưu thay đổi.");
      window.dispatchEvent(new Event(OWNER_VENUES_CHANGED));
      setReload((r) => r + 1);
    } catch (err) {
      setSaveError(withCode(err));
    } finally {
      setPending(false);
    }
  }

  const summaries: Record<Part, string> = {
    info: infoSummary(draft.info),
    online: draft.online ? "Đang bật · nút “Đặt phòng” hiện trên trang quán" : "Đang tắt · khách gọi điện cho quán",
    hours: hoursSummary(draft.hours),
    rooms: roomsSummary(draft.rooms),
    prices: data.priceOrigin
      ? `Xác nhận ngày ${formatDate(data.priceConfirmedAt!)}${draft.prices.effectiveFrom ? ` · áp dụng từ ${formatDate(draft.prices.effectiveFrom)}` : ""}`
      : "Chưa có bảng giá",
  };

  return (
    <div className="flex items-start gap-12">
      <aside className="sticky top-24 hidden w-[340px] shrink-0 flex-col gap-3 lg:flex xl:w-[380px]">
        <h1 className="mb-2 text-[26px] leading-8 font-semibold tracking-[-0.01em]">Trình chỉnh sửa quán</h1>
        <div className="mb-2 flex items-center gap-3">
          <VenueThumb name={info.name} src={info.avatar?.url} className="size-16 rounded-xl text-xl" />
          <div className="flex min-w-0 flex-col gap-1">
            <b className="truncate font-semibold">{info.name}</b>
            <StatusBadge status={ownerVenueStatus(info.status)} className="self-start" />
          </div>
        </div>
        <nav aria-label="Các mục của quán" className="flex flex-col gap-3">
          {PARTS.map((p) => (
            <a
              key={p.id}
              href={`#${p.id}`}
              className={cn(
                "flex flex-col gap-1 rounded-card border border-border-soft px-5 py-4 transition-colors hover:border-foreground",
                errorPart === p.id && "border-2 border-destructive px-[19px] py-[15px]",
              )}
            >
              <b className="flex items-center gap-2 font-semibold">
                {p.label}
                {changed.includes(p.id) && <span className="size-2 rounded-full bg-amber-500" aria-label="có thay đổi chưa lưu" />}
              </b>
              <span className="truncate text-sm text-text-secondary">{summaries[p.id]}</span>
            </a>
          ))}
        </nav>
      </aside>

      <div className="flex min-w-0 max-w-[900px] flex-1 flex-col">
        <h1 className="mb-4 text-[26px] leading-8 font-semibold lg:hidden">Trình chỉnh sửa quán</h1>
        {data.awaitingConfirmation > 0 && (
          <Notice
            tone="warning"
            className="mb-6"
            title={`${data.awaitingConfirmation} thay đổi từ fanpage đang chờ bạn xác nhận`}
            action={
              <Button asChild size="sm" variant="outline" className="bg-card">
                <Link href={`/owner/venues/${id}/confirm`}>Xem và xác nhận</Link>
              </Button>
            }
          />
        )}

        <Section id="info" title="Thông tin quán">
          <InfoSection venue={info} value={draft.info} onChange={(v) => set("info", v)} disabled={pending} errors={fieldErrors} />
        </Section>

        <Section id="online" title="Nhận đặt online">
          <label className="flex items-start justify-between gap-6 rounded-card border border-border-soft p-5">
            <span className="flex flex-col gap-1">
              <b className="font-semibold">Cho khách đặt phòng trên Music Box</b>
              <span className="text-sm text-text-secondary">
                Tắt khi quán tạm ngừng nhận đặt trước: nút “Đặt phòng” ẩn đi, khách được nhắc gọi điện cho quán. Đơn đã đặt vẫn giữ.
              </span>
            </span>
            <Switch checked={draft.online} onCheckedChange={(c) => set("online", c)} disabled={pending} aria-label="Nhận đặt online" />
          </label>
        </Section>

        <Section
          id="hours"
          title="Giờ mở cửa"
          description="Giờ đóng nhỏ hơn giờ mở được hiểu là qua đêm, sang ngày hôm sau; 00:00 – 00:00 là mở 24 giờ."
        >
          <HoursSection value={draft.hours} onChange={(v) => set("hours", v)} disabled={pending} problems={hourProblems} />
        </Section>

        <Section id="rooms" title="Phòng" description="Loại phòng dùng trong bảng giá; phòng dùng khi khách đặt lịch.">
          <RoomsSection value={draft.rooms} onChange={(v) => set("rooms", v)} disabled={pending} />
        </Section>

        <Section
          id="prices"
          title="Bảng giá"
          badge={data.priceOrigin ? <StatusBadge status={priceOrigin(data.priceOrigin as PriceOrigin)} /> : null}
          description="Giá áp dụng theo ngày khách sử dụng phòng. Đơn đã đặt giữ nguyên giá."
          last
        >
          {data.scheduledPriceDates?.length > 0 && (
            <p className="mb-3 text-sm text-text-secondary">
              Đã lên lịch đổi giá ngày {data.scheduledPriceDates.map((day) => formatDate(day)).join(", ")}.
              Bên dưới là bảng giá hiện tại. Lưu cùng ngày sẽ thay bảng giá đã lên lịch cho ngày đó.
            </p>
          )}
          <PriceDraftEditor
            draft={draft.prices}
            current={data.priceList}
            editable={!pending}
            onChange={(v) => set("prices", v)}
            effectiveHint="Bỏ trống: áp dụng từ ngày lưu."
          />
        </Section>

        <div className="sticky bottom-0 z-20 -mx-5 flex flex-wrap items-center justify-between gap-3 border-t border-divider bg-background px-5 py-4 md:mx-0 md:px-0">
          <span className={cn("text-sm", saveError ? "text-destructive-foreground" : "text-text-secondary")} role="status">
            {saveError
              ? `${saveError.text}${errorPart ? ` · ở ${PARTS.find((p) => p.id === errorPart)!.label}` : ""}`
              : changed.length > 0
                ? `${changed.length} mục có thay đổi chưa lưu: ${changed.map((c) => PARTS.find((p) => p.id === c)!.label).join(", ")}`
                : "Mọi thay đổi đã được lưu"}
          </span>
          <div className="flex items-center gap-4">
            {changed.length > 0 && (
              <Button
                variant="link"
                disabled={pending}
                onClick={() => {
                  setDraft(saved);
                  setSaveError(null);
                }}
              >
                Hủy
              </Button>
            )}
            <Button variant="tool" size="lg" loading={pending} disabled={changed.length === 0} onClick={() => void save()}>
              Lưu
            </Button>
          </div>
        </div>
      </div>
    </div>
  );
}

type SectionProps = { id: Part; title: string; description?: string; badge?: React.ReactNode; last?: boolean; children: React.ReactNode };

function Section({ id, title, description, badge, last, children }: SectionProps) {
  return (
    <section
      id={id}
      aria-labelledby={`${id}-heading`}
      className={cn("flex scroll-mt-24 flex-col gap-5 py-8 first-of-type:pt-0", !last && "border-b border-divider")}
    >
      <div className="flex flex-col gap-1">
        <h2 id={`${id}-heading`} className="flex flex-wrap items-center gap-2.5 text-[22px] leading-7 font-semibold">
          {title}
          {badge}
        </h2>
        {description && <p className="text-sm text-text-secondary">{description}</p>}
      </div>
      {children}
    </section>
  );
}

/** The save error plus the server's error code, to tell which part it belongs to. */
function withCode(err: unknown): SaveError & { code?: string } {
  const code = err instanceof ApiError ? err.code : undefined;
  return { ...toSaveError(err), code };
}

/** Codes the server answers for one part of the listing. */
function errorPartOf(err: SaveError & { code?: string }): Part | null {
  const code = err.code ?? "";
  if (code.startsWith("PRICE")) return "prices";
  if (code.startsWith("ROOM")) return "rooms";
  return null;
}
