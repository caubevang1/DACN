"use client";

import Link from "next/link";
import { useEffect, useState } from "react";
import { useAuth } from "@/lib/auth/AuthProvider";
import { formatDateTime } from "@/lib/types/pipeline";
import { type MyRequest, type OwnedVenue, REMOVAL_SCOPE_LABEL, REQUEST_STATUS_LABEL } from "@/lib/types/owner";

const STATUS_TONE: Record<string, string> = {
  PENDING: "bg-amber-100 text-amber-800 dark:bg-amber-950 dark:text-amber-200",
  APPROVED: "bg-emerald-100 text-emerald-800 dark:bg-emerald-950 dark:text-emerald-200",
  DONE: "bg-emerald-100 text-emerald-800 dark:bg-emerald-950 dark:text-emerald-200",
  REJECTED: "bg-red-100 text-red-800 dark:bg-red-950 dark:text-red-200",
};

/** Owned venues, the user's claims and removal requests. */
export default function OwnerHome() {
  const { authRequest } = useAuth();
  const [venues, setVenues] = useState<OwnedVenue[] | null>(null);
  const [claims, setClaims] = useState<MyRequest[]>([]);
  const [removals, setRemovals] = useState<MyRequest[]>([]);

  useEffect(() => {
    let cancelled = false;
    Promise.all([
      authRequest<OwnedVenue[]>("/owner/venues"),
      authRequest<MyRequest[]>("/me/claims"),
      authRequest<MyRequest[]>("/me/removal-requests"),
    ])
      .then(([v, c, r]) => {
        if (cancelled) return;
        setVenues(v);
        setClaims(c);
        setRemovals(r);
      })
      .catch(() => !cancelled && setVenues([]));
    return () => {
      cancelled = true;
    };
  }, [authRequest]);

  if (venues === null) return <p className="text-sm text-zinc-500">Đang tải…</p>;

  return (
    <div className="flex flex-col gap-8">
      <section className="flex flex-col gap-3">
        <h2 className="text-lg font-semibold">Quán bạn quản lý</h2>
        {venues.length === 0 ? (
          <p className="text-sm text-zinc-500">
            Bạn chưa quản lý quán nào. Mở trang quán và bấm “Bạn là chủ quán này?”, hoặc{" "}
            <Link href="/owner/claim" className="underline">
              tìm quán để gửi yêu cầu nhận quán
            </Link>
            .
          </p>
        ) : (
          <ul className="grid gap-3 sm:grid-cols-2">
            {venues.map((v) => (
              <li key={v.id} className="flex flex-col gap-2 rounded-xl border border-zinc-200 p-4 dark:border-zinc-800">
                <div className="flex items-start justify-between gap-2">
                  <Link href={`/owner/venues/${v.id}`} className="font-semibold hover:underline">
                    {v.name}
                  </Link>
                  {v.status !== "ACTIVE" && <span className="text-xs text-zinc-500">{v.status === "HIDDEN" ? "Đang ẩn" : "Đã đóng cửa"}</span>}
                </div>
                <div className="flex flex-wrap gap-3 text-sm">
                  <Link href={`/owner/venues/${v.id}`} className="underline">
                    Sửa thông tin, bảng giá
                  </Link>
                  <Link href={`/owner/venues/${v.id}/submit`} className="underline">
                    Gửi bài mới
                  </Link>
                  {v.awaiting > 0 && (
                    <Link href={`/owner/venues/${v.id}/confirm`} className="rounded-full bg-amber-100 px-2 font-medium text-amber-800 dark:bg-amber-950 dark:text-amber-200">
                      {v.awaiting} thay đổi chờ xác nhận
                    </Link>
                  )}
                  <Link href={`/venues/${v.slug}`} className="text-zinc-500 underline">
                    Xem trang quán
                  </Link>
                </div>
              </li>
            ))}
          </ul>
        )}
      </section>

      <RequestList title="Yêu cầu nhận quán" items={claims} empty="Chưa có yêu cầu nào." />
      {removals.length > 0 && <RequestList title="Yêu cầu gỡ thông tin" items={removals} empty="" />}
    </div>
  );
}

function RequestList({ title, items, empty }: { title: string; items: MyRequest[]; empty: string }) {
  return (
    <section className="flex flex-col gap-3">
      <div className="flex items-center justify-between">
        <h2 className="text-lg font-semibold">{title}</h2>
        {title === "Yêu cầu nhận quán" && (
          <Link href="/owner/claim" className="text-sm underline">
            Nhận quán khác
          </Link>
        )}
      </div>
      {items.length === 0 ? (
        <p className="text-sm text-zinc-500">{empty}</p>
      ) : (
        <ul className="divide-y divide-zinc-200 rounded-xl border border-zinc-200 text-sm dark:divide-zinc-800 dark:border-zinc-800">
          {items.map((r) => (
            <li key={r.id} className="flex flex-wrap items-center gap-x-3 gap-y-1 px-4 py-3">
              <Link href={`/venues/${r.venueSlug}`} className="font-medium hover:underline">
                {r.venueName}
              </Link>
              {r.scope && <span className="text-zinc-500">{REMOVAL_SCOPE_LABEL[r.scope]}</span>}
              <span className={`rounded-full px-2 py-0.5 text-xs ${STATUS_TONE[r.status] ?? ""}`}>{REQUEST_STATUS_LABEL[r.status]}</span>
              <span className="ml-auto text-xs text-zinc-500">{formatDateTime(r.createdAt)}</span>
              {r.reviewNote && <p className="w-full text-zinc-600 dark:text-zinc-400">Ghi chú: {r.reviewNote}</p>}
            </li>
          ))}
        </ul>
      )}
    </section>
  );
}
