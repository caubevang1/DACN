"use client";

import Link from "next/link";
import { useRouter } from "next/navigation";
import { useEffect, useState } from "react";
import { useAuth } from "@/lib/auth/AuthProvider";
import type { NotificationPage, NotificationView } from "@/lib/types/owner";
import { formatDateTime } from "@/lib/types/pipeline";

/** The user's notifications; opening one marks it read. */
export default function NotificationList() {
  const { authRequest } = useAuth();
  const router = useRouter();
  const [page, setPage] = useState<NotificationPage | null>(null);
  const [reload, setReload] = useState(0);

  useEffect(() => {
    let cancelled = false;
    authRequest<NotificationPage>("/me/notifications?limit=50")
      .then((p) => !cancelled && setPage(p))
      .catch(() => !cancelled && setPage({ items: [], unread: 0 }));
    return () => {
      cancelled = true;
    };
  }, [authRequest, reload]);

  const changed = () => {
    setReload((r) => r + 1);
    window.dispatchEvent(new Event("notifications-changed"));
  };

  async function open(n: NotificationView) {
    if (!n.readAt) await authRequest(`/me/notifications/${n.id}/read`, { method: "POST" }).catch(() => {});
    if (n.link) router.push(n.link);
    else changed();
  }

  async function readAll() {
    await authRequest("/me/notifications/read-all", { method: "POST" }).catch(() => {});
    changed();
  }

  if (!page) return <p className="text-sm text-zinc-500">Đang tải…</p>;
  if (page.items.length === 0) return <p className="text-sm text-zinc-500">Chưa có thông báo nào.</p>;

  return (
    <div className="flex flex-col gap-3">
      {page.unread > 0 && (
        <button type="button" onClick={readAll} className="self-end text-sm underline">
          Đánh dấu đã đọc tất cả
        </button>
      )}
      <ul className="divide-y divide-zinc-200 rounded-xl border border-zinc-200 dark:divide-zinc-800 dark:border-zinc-800">
        {page.items.map((n) => (
          <li key={n.id}>
            <button
              type="button"
              onClick={() => open(n)}
              className={`flex w-full flex-col gap-1 px-4 py-3 text-left text-sm hover:bg-zinc-50 dark:hover:bg-zinc-900 ${n.readAt ? "text-zinc-500" : ""}`}
            >
              <span className="flex items-start gap-2">
                {!n.readAt && <span className="mt-1.5 size-2 shrink-0 rounded-full bg-red-600" aria-label="Chưa đọc" />}
                <span className="whitespace-pre-line">{n.content}</span>
              </span>
              <span className="text-xs text-zinc-500">
                {formatDateTime(n.createdAt)}
                {n.link && " · bấm để xem"}
              </span>
            </button>
          </li>
        ))}
      </ul>
      <p className="text-xs text-zinc-500">
        Thông báo cũng được gửi qua email, và qua thông báo đẩy hoặc Telegram nếu bạn bật trong <Link href="/account" className="underline">Tài khoản</Link>
      </p>
    </div>
  );
}
