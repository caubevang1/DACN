"use client";

import { AlarmClock, Bell, BellOff, CheckCheck, CircleCheck, CircleX, Hourglass, PartyPopper, Sparkles, Ticket } from "lucide-react";
import Link from "next/link";
import { useRouter } from "next/navigation";
import { useEffect, useState } from "react";
import { Count } from "@/components/common/Count";
import { SkeletonRows } from "@/components/common/Loading";
import { Toggle } from "@/components/ui/toggle";
import { useAuth } from "@/lib/auth/AuthProvider";
import type { NotificationPage, NotificationView } from "@/lib/types/owner";
import { relativeTime } from "@/lib/ui/time";
import { cn } from "@/lib/utils";

/** Icon and tint per notification type (backend Notifier constants). */
const KIND: Record<string, { icon: typeof Bell; tone: string }> = {
  BOOKING_CONFIRMED: { icon: CircleCheck, tone: "bg-success-soft text-emerald-700" },
  BOOKING_PENDING: { icon: Hourglass, tone: "bg-warning-soft text-amber-800" },
  NEW_BOOKING: { icon: Ticket, tone: "bg-warning-soft text-amber-800" },
  BOOKING_REMINDER: { icon: AlarmClock, tone: "bg-info-soft text-blue-700" },
  BOOKING_CANCELLED: { icon: CircleX, tone: "bg-destructive-soft text-red-700" },
  BOOKING_COMPLETED: { icon: PartyPopper, tone: "bg-muted text-zinc-600" },
  CHANGES_TO_CONFIRM: { icon: Sparkles, tone: "bg-accent text-violet-700" },
};
const OTHER = { icon: Bell, tone: "bg-muted text-zinc-600" };

/** The user's notifications; opening one marks it read. */
export default function NotificationList() {
  const { authRequest } = useAuth();
  const router = useRouter();
  const [page, setPage] = useState<NotificationPage | null>(null);
  const [reload, setReload] = useState(0);
  const [tab, setTab] = useState<"all" | "unread">("all");
  // relative times are counted from the moment the list arrived
  const [now, setNow] = useState(0);

  useEffect(() => {
    let cancelled = false;
    authRequest<NotificationPage>("/me/notifications?limit=50")
      .then((p) => {
        if (cancelled) return;
        setPage(p);
        setNow(Date.now());
      })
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

  const items = page ? (tab === "unread" ? page.items.filter((n) => !n.readAt) : page.items) : [];

  return (
    <div className="flex flex-col">
      <div className="mb-4 flex items-center justify-between gap-3">
        <h1 className="text-[26px] leading-8 font-semibold tracking-[-.01em] md:text-[32px] md:leading-[38px]">Thông báo</h1>
        {page && page.unread > 0 && (
          <button type="button" onClick={() => void readAll()} className="cursor-pointer text-sm font-semibold underline underline-offset-2">
            Đánh dấu đã đọc tất cả
          </button>
        )}
      </div>
      <div className="mb-2 flex gap-2" role="group" aria-label="Lọc thông báo">
        <Toggle variant="pill" size="pill" pressed={tab === "all"} onPressedChange={() => setTab("all")} className="text-sm font-normal">
          Tất cả
        </Toggle>
        <Toggle variant="pill" size="pill" pressed={tab === "unread"} onPressedChange={() => setTab("unread")} className="gap-2 text-sm font-normal">
          Chưa đọc
          <Count value={page?.unread ?? 0} />
        </Toggle>
      </div>

      {!page ? (
        <SkeletonRows rows={4} />
      ) : items.length === 0 ? (
        <div className="mt-6 flex flex-col items-center gap-2 rounded-card border border-dashed border-border-soft bg-background p-8 text-center">
          {tab === "unread" ? <CheckCheck className="size-6" aria-hidden /> : <BellOff className="size-6" aria-hidden />}
          <b className="text-lg font-semibold">{tab === "unread" ? "Bạn đã đọc hết thông báo." : "Chưa có thông báo nào."}</b>
          <span className="text-sm text-text-secondary">Xác nhận đơn và nhắc giờ đặt sẽ hiện ở đây.</span>
        </div>
      ) : (
        <ul>
          {items.map((n) => {
            const { icon: Icon, tone } = KIND[n.type] ?? OTHER;
            const [title, ...rest] = n.content.split("\n");
            const unread = !n.readAt;
            return (
              <li key={n.id} className="border-b border-divider last:border-0">
                <button
                  type="button"
                  onClick={() => void open(n)}
                  className="flex w-full cursor-pointer items-start gap-4 py-5 text-left outline-none hover:bg-background focus-visible:bg-muted"
                >
                  <span className={cn("flex size-12 shrink-0 items-center justify-center rounded-full", tone)}>
                    <Icon className="size-5" aria-hidden />
                  </span>
                  <span className="flex min-w-0 flex-1 flex-col gap-0.5">
                    <span className={unread ? "font-semibold" : ""}>{title}</span>
                    {rest.length > 0 && <span className="text-sm whitespace-pre-line text-text-secondary">{rest.join("\n")}</span>}
                    <span className="text-xs text-text-secondary">{relativeTime(n.createdAt, now)}</span>
                  </span>
                  {unread && <span className="mt-1.5 size-2.5 shrink-0 rounded-full bg-primary" aria-label="Chưa đọc" />}
                </button>
              </li>
            );
          })}
        </ul>
      )}
      <p className="mt-6 text-xs text-muted-foreground">
        Thông báo cũng được gửi qua email, và qua thông báo trình duyệt hoặc Telegram nếu bạn bật trong{" "}
        <Link href="/account/profile#notifications" className="font-semibold text-foreground underline underline-offset-2">
          Tài khoản
        </Link>
        .
      </p>
    </div>
  );
}
