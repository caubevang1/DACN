"use client";

import Link from "next/link";
import { use, useCallback, useEffect, useState } from "react";
import PriceDraftEditor from "@/components/admin/PriceDraftEditor";
import VenueEditor from "@/components/admin/VenueEditor";
import { FormMessage } from "@/components/auth/FormField";
import OpeningHoursEditor from "@/components/owner/OpeningHoursEditor";
import RoomsEditor, { type RoomsBody } from "@/components/owner/RoomsEditor";
import { ApiError } from "@/lib/api/client";
import { useAuth } from "@/lib/auth/AuthProvider";
import type { VenueEditView } from "@/lib/types/admin";
import type { HourView, OwnerVenueData } from "@/lib/types/owner";
import { formatDate, type PriceDraft } from "@/lib/types/pipeline";

const ORIGIN_LABEL: Record<string, string> = {
  OWNER: "chủ quán nhập",
  OWNER_CONFIRMED: "chủ quán xác nhận",
  ADMIN: "quản trị viên nhập",
  AI: "đọc từ bài đăng",
};

const EMPTY: PriceDraft = { effectiveFrom: null, roomTypes: [], rules: [], notes: null };

/** Owner portal for one venue: info, opening hours, rooms, price list. Changes are published immediately. */
export default function OwnerVenuePanel({ params }: { params: Promise<{ id: string }> }) {
  const { id } = use(params);
  const { authRequest } = useAuth();
  const [info, setInfo] = useState<VenueEditView | null>(null);
  const [data, setData] = useState<OwnerVenueData | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [reload, setReload] = useState(0);

  useEffect(() => {
    let cancelled = false;
    Promise.all([authRequest<VenueEditView>(`/owner/venues/${id}/info`), authRequest<OwnerVenueData>(`/owner/venues/${id}`)])
      .then(([i, d]) => {
        if (cancelled) return;
        setInfo(i);
        setData(d);
      })
      .catch((err) => !cancelled && setError(err instanceof ApiError ? err.message : "Không tải được dữ liệu quán"));
    return () => {
      cancelled = true;
    };
  }, [authRequest, id, reload]);

  /** Saves one section; any save bumps the venue version, so everything is reloaded afterwards. */
  const save = useCallback(
    async (path: string, body: Record<string, unknown>) => {
      if (!data) return;
      try {
        await authRequest<OwnerVenueData>(`/owner/venues/${id}/${path}`, { method: "PUT", body: { venueVersion: data.dataVersion, ...body } });
      } finally {
        setReload((r) => r + 1);
      }
    },
    [authRequest, data, id],
  );

  if (error) return <FormMessage tone="error">{error}</FormMessage>;
  if (!info || !data) return <p className="text-sm text-zinc-500">Đang tải…</p>;

  return (
    <div className="flex flex-col gap-10">
      {data.awaitingConfirmation > 0 && (
        <p className="rounded-lg border border-amber-200 bg-amber-50 px-4 py-3 text-sm text-amber-800 dark:border-amber-900 dark:bg-amber-950 dark:text-amber-200">
          Có {data.awaitingConfirmation} thay đổi từ bài bạn gửi đang chờ xác nhận.{" "}
          <Link href={`/owner/venues/${id}/confirm`} className="font-medium underline">
            Xem và xác nhận
          </Link>
        </p>
      )}

      <Section title="Thông tin quán" hint="Trạng thái, chuỗi và fanpage do quản trị viên quản lý.">
        <VenueEditor key={info.dataVersion} venue={info} owner onSaved={() => setReload((r) => r + 1)} />
      </Section>

      <Section title="Giờ mở cửa">
        <OpeningHoursEditor key={`h${data.dataVersion}`} hours={data.openingHours} onSave={(hours: HourView[]) => save("opening-hours", { hours })} />
      </Section>

      <Section title="Phòng" hint="Loại phòng dùng trong bảng giá; phòng dùng khi khách đặt lịch.">
        <RoomsEditor key={`r${data.dataVersion}`} roomTypes={data.roomTypes} rooms={data.rooms} onSave={(body: RoomsBody) => save("rooms", body)} />
      </Section>

      <Section
        title="Bảng giá"
        hint={
          data.priceOrigin
            ? `Bảng đang hiển thị: ${ORIGIN_LABEL[data.priceOrigin] ?? data.priceOrigin}, ngày ${formatDate(data.priceConfirmedAt)}. Lưu là công bố ngay.`
            : "Quán chưa có bảng giá. Lưu là công bố ngay."
        }
      >
        <PriceEditor key={`p${data.dataVersion}`} current={data.priceList} onSave={(draft) => save("price-list", { draft })} />
      </Section>
    </div>
  );
}

function Section({ title, hint, children }: { title: string; hint?: string; children: React.ReactNode }) {
  return (
    <section className="flex flex-col gap-3 rounded-xl border border-zinc-200 p-5 dark:border-zinc-800">
      <div>
        <h2 className="text-lg font-semibold">{title}</h2>
        {hint && <p className="text-sm text-zinc-500">{hint}</p>}
      </div>
      {children}
    </section>
  );
}

function PriceEditor({ current, onSave }: { current: PriceDraft | null; onSave: (d: PriceDraft) => Promise<void> }) {
  const [draft, setDraft] = useState<PriceDraft>(current ?? EMPTY);
  const [pending, setPending] = useState(false);
  const [message, setMessage] = useState<{ tone: "error" | "success"; text: string; problems?: string[] } | null>(null);

  async function save() {
    setPending(true);
    setMessage(null);
    try {
      await onSave({ ...draft, warnings: undefined });
      setMessage({ tone: "success", text: "Đã công bố bảng giá mới." });
    } catch (err) {
      const problems = err instanceof ApiError ? ((err.body as { problems?: string[] } | undefined)?.problems ?? []) : [];
      setMessage({ tone: "error", text: err instanceof ApiError ? err.message : "Lưu thất bại", problems });
    } finally {
      setPending(false);
    }
  }

  return (
    <div className="flex flex-col gap-3">
      {message && (
        <FormMessage tone={message.tone}>
          {message.text}
          {message.problems && message.problems.length > 0 && (
            <ul className="mt-1 list-disc pl-5">
              {message.problems.map((p) => (
                <li key={p}>{p}</li>
              ))}
            </ul>
          )}
        </FormMessage>
      )}
      <PriceDraftEditor draft={draft} current={current} editable={!pending} onChange={setDraft} />
      <div>
        <button type="button" onClick={save} disabled={pending} className="rounded-lg bg-zinc-900 px-4 py-2 text-sm font-semibold text-white disabled:opacity-60 dark:bg-zinc-100 dark:text-zinc-900">
          Công bố bảng giá
        </button>
      </div>
    </div>
  );
}
