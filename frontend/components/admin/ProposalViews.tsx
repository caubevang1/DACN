"use client";

import { ExternalLink } from "lucide-react";
import Link from "next/link";
import { DiffCell } from "@/components/common/DiffCell";
import { LazyCompareMap } from "@/components/map/lazy";
import { Badge } from "@/components/ui/badge";
import type { AddressDraft, MergeDraft, VenueBrief } from "@/lib/types/pipeline";
import { formatDate, weekdayLong } from "@/lib/venue/format";

export type AddressCurrent = { address: string | null; ward: string | null; lat: number | null; lng: number | null };

function Row({ label, children }: { label: string; children: React.ReactNode }) {
  return (
    <div className="grid grid-cols-[7.5rem_1fr] gap-3 border-b border-zinc-100 py-2.5 text-sm last:border-0">
      <dt className="text-muted-foreground">{label}</dt>
      <dd className="min-w-0">{children}</dd>
    </div>
  );
}

/** Geocoding result next to the stored address, with both points on a map. */
export function AddressView({ draft, current }: { draft: AddressDraft; current: AddressCurrent }) {
  return (
    <div className="flex flex-col">
      <div className="isolate h-72 border-b">
        <LazyCompareMap
          before={current.lat != null && current.lng != null ? { lat: current.lat, lng: current.lng, label: "Hiện tại" } : null}
          after={{ lat: draft.lat, lng: draft.lng, label: "Đề xuất" }}
        />
      </div>
      <dl className="px-5 py-2">
        <Row label="Địa chỉ">
          <DiffCell before={current.address && current.address !== draft.address ? current.address : null} after={draft.address} />
        </Row>
        <Row label="Phường">
          <span className="flex flex-wrap items-center gap-2">
            {draft.ward ?? "—"}
            {draft.wardMatched ? (
              <Badge variant="success">Khớp phường đã khai</Badge>
            ) : (
              current.ward && <Badge variant="warning">Khác phường đã khai ({current.ward})</Badge>
            )}
          </span>
        </Row>
        <Row label="Tọa độ">
          <span className="flex flex-wrap items-center gap-2 tabular-nums">
            {draft.lat.toFixed(6)}, {draft.lng.toFixed(6)}
            {draft.movedMeters > 0 && <span className="text-muted-foreground">dịch {Math.round(draft.movedMeters)} m</span>}
            {draft.approximate && <Badge variant="warning">Gần đúng (không tìm thấy số nhà)</Badge>}
          </span>
        </Row>
        {draft.displayName && (
          <Row label="OpenStreetMap">
            <span className="text-muted-foreground">{draft.displayName}</span>
          </Row>
        )}
      </dl>
    </div>
  );
}

/** Two venues suspected to be the same place: which one stays, which one is merged into it. */
export function MergeView({ draft, current }: { draft: MergeDraft; current: { keep: VenueBrief | null; merge: VenueBrief | null } }) {
  return (
    <div className="flex flex-col gap-4 p-5">
      <p className="text-sm">
        Gộp <b className="font-semibold">{draft.mergeName}</b> vào <b className="font-semibold">{draft.keepName}</b>. Quán bị gộp chuyển sang trạng
        thái “đã gộp”, đường dẫn cũ tự chuyển sang quán giữ lại.
      </p>
      <div className="flex flex-wrap gap-2">
        {draft.distanceMeters != null && <Badge variant="outline">Cách nhau {Math.round(draft.distanceMeters)} m</Badge>}
        <Badge variant="outline">Tên giống {Math.round(draft.nameSimilarity * 100)}%</Badge>
        {draft.samePhone && <Badge variant="warning">Trùng số điện thoại</Badge>}
      </div>
      {draft.reason && <p className="text-[13px] text-muted-foreground">{draft.reason}</p>}
      <div className="grid gap-3 sm:grid-cols-2">
        {(
          [
            ["Giữ lại", current.keep, false],
            ["Gộp vào quán giữ lại", current.merge, true],
          ] as const
        ).map(([label, v, merged]) => (
          <div
            key={label}
            className={merged ? "rounded-lg border border-dashed bg-background p-3.5" : "rounded-lg border border-accent-border bg-accent/40 p-3.5"}
          >
            <p className="text-[11px] font-semibold tracking-wider text-muted-foreground uppercase">{label}</p>
            {v ? (
              <dl className="mt-1.5 flex flex-col gap-0.5 text-[13px]">
                <dt className="sr-only">Tên</dt>
                <dd>
                  <Link
                    href={`/venues/${v.slug}`}
                    target="_blank"
                    className="inline-flex items-center gap-1 text-sm font-semibold hover:text-primary"
                  >
                    {v.name}
                    <ExternalLink className="size-3.5" aria-hidden />
                  </Link>
                </dd>
                <dd>{v.address ?? "Chưa có địa chỉ"}</dd>
                <dd className="text-muted-foreground tabular-nums">{v.phone ?? "Chưa có số điện thoại"}</dd>
                <dd className="text-muted-foreground">{v.ownerEmail ? `Chủ quán: ${v.ownerEmail}` : "Chưa có chủ quán"}</dd>
                {v.status === "MERGED" && (
                  <dd>
                    <Badge variant="danger">Đã gộp trước đó</Badge>
                  </dd>
                )}
              </dl>
            ) : (
              <p className="mt-1.5 text-[13px] text-muted-foreground">Không còn tồn tại.</p>
            )}
          </div>
        ))}
      </div>
    </div>
  );
}

type Hour = { weekday: number; open: string; close: string };

const hoursOf = (hours: Hour[], weekday: number) =>
  hours
    .filter((h) => h.weekday === weekday)
    .map((h) => (h.open === "00:00" && h.close === "00:00" ? "24 giờ" : `${h.open}–${h.close}`))
    .join(", ") || "Đóng cửa";

/** A weekly schedule read from a post next to the one shown now; changed days are marked. */
export function HoursView({
  draft,
  current,
  problems,
}: {
  draft: { hours: Hour[] | null; effectiveFrom: string | null };
  current: Hour[];
  problems: string[];
}) {
  const proposed = draft.hours ?? [];
  return (
    <div className="flex flex-col gap-3 px-5 py-3">
      <dl>
        {[1, 2, 3, 4, 5, 6, 7].map((d) => {
          const before = hoursOf(current, d);
          const after = hoursOf(proposed, d);
          return (
            <Row key={d} label={weekdayLong(d)}>
              <span className="tabular-nums">
                <DiffCell before={before !== after ? before : null} after={after} />
              </span>
            </Row>
          );
        })}
      </dl>
      {draft.effectiveFrom && <p className="text-xs text-muted-foreground">Áp dụng từ {formatDate(draft.effectiveFrom)} theo bài đăng.</p>}
      {problems.length > 0 && (
        <ul className="list-disc rounded-lg bg-destructive-soft py-2 pr-3 pl-7 text-sm text-destructive-foreground">
          {problems.map((p) => (
            <li key={p}>{p}</li>
          ))}
        </ul>
      )}
    </div>
  );
}
