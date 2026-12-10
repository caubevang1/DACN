"use client";

import { useCallback, useEffect, useRef, useState } from "react";
import { Notice } from "@/components/common/Notice";
import { StatusBadge } from "@/components/common/StatusBadge";
import { Button } from "@/components/ui/button";
import { Switch } from "@/components/ui/switch";
import { ApiError, apiRequest } from "@/lib/api/client";
import { useAuth } from "@/lib/auth/AuthProvider";
import { currentPushSubscription, subscriptionBody, subscriptionPath } from "@/lib/push";
import type { User } from "@/lib/types/auth";
import type { TelegramStatus } from "@/lib/types/booking";

type Feedback = { tone: "error" | "success"; text: string } | null;

/** Notification channels besides in-app and email, as settings rows: Web Push on this browser, Telegram. */
export default function NotificationSettings() {
  return (
    <>
      <PushSetting />
      <TelegramSetting />
    </>
  );
}

/** One settings row: title and current value on the left, the action on the right, a note under it. */
export function SettingRow({
  title,
  value,
  action,
  children,
  id,
}: {
  title: React.ReactNode;
  value?: React.ReactNode;
  action?: React.ReactNode;
  children?: React.ReactNode;
  id?: string;
}) {
  return (
    <div className="flex flex-col gap-3.5 border-b border-divider py-[22px]">
      <div className="flex items-center justify-between gap-6">
        <div className="flex min-w-0 flex-col gap-0.5">
          <b id={id} className="flex flex-wrap items-center gap-2 font-semibold">
            {title}
          </b>
          {value && <span className="text-sm text-text-secondary">{value}</span>}
        </div>
        {action && <div className="shrink-0">{action}</div>}
      </div>
      {children}
    </div>
  );
}

function PushSetting() {
  const { authRequest } = useAuth();
  const [state, setState] = useState<"loading" | "unsupported" | "off-server" | "on" | "off" | "denied">("loading");
  const [busy, setBusy] = useState(false);
  const [feedback, setFeedback] = useState<Feedback>(null);
  const key = useRef<string | null>(null);

  useEffect(() => {
    let alive = true;
    (async () => {
      if (!("serviceWorker" in navigator) || !("PushManager" in window) || !("Notification" in window)) {
        if (alive) setState("unsupported");
        return;
      }
      try {
        const { publicKey } = await apiRequest<{ publicKey: string | null }>("/push/public-key");
        key.current = publicKey;
        if (!publicKey) {
          if (alive) setState("off-server");
          return;
        }
        await navigator.serviceWorker.ready;
        const sub = await currentPushSubscription();
        if (sub && Notification.permission === "granted") {
          // re-register: binds this browser to the signed-in account and restores a row the server dropped
          await authRequest("/me/push-subscriptions", { method: "POST", body: subscriptionBody(sub) });
        }
        if (alive) setState(Notification.permission === "denied" ? "denied" : sub ? "on" : "off");
      } catch {
        if (alive) setState("unsupported");
      }
    })();
    return () => {
      alive = false;
    };
  }, [authRequest]);

  async function enable() {
    if (!key.current) return;
    setBusy(true);
    setFeedback(null);
    try {
      const permission = await Notification.requestPermission();
      if (permission !== "granted") {
        setState(permission === "denied" ? "denied" : "off");
        return;
      }
      const reg = await navigator.serviceWorker.ready;
      const sub =
        (await reg.pushManager.getSubscription()) ??
        (await reg.pushManager.subscribe({ userVisibleOnly: true, applicationServerKey: decodeKey(key.current) }));
      await authRequest("/me/push-subscriptions", { method: "POST", body: subscriptionBody(sub) });
      setState("on");
      setFeedback({ tone: "success", text: "Đã bật thông báo đẩy trên trình duyệt này." });
    } catch (err) {
      setFeedback({ tone: "error", text: err instanceof ApiError ? err.message : "Không bật được thông báo đẩy" });
    } finally {
      setBusy(false);
    }
  }

  async function disable() {
    setBusy(true);
    setFeedback(null);
    try {
      const sub = await currentPushSubscription();
      if (sub) {
        await authRequest(subscriptionPath(sub), { method: "DELETE" });
        await sub.unsubscribe();
      }
      setState("off");
    } catch (err) {
      setFeedback({ tone: "error", text: err instanceof ApiError ? err.message : "Không tắt được thông báo đẩy" });
    } finally {
      setBusy(false);
    }
  }

  const note =
    state === "loading"
      ? "Đang kiểm tra…"
      : state === "unsupported"
        ? "Trình duyệt này chưa hỗ trợ. Trên iPhone, mở trang bằng Safari, chọn Chia sẻ → Thêm vào Màn hình chính rồi mở từ màn hình chính. Bạn cũng có thể dùng Telegram."
        : state === "off-server"
          ? "Máy chủ chưa bật thông báo đẩy."
          : state === "denied"
            ? "Bạn đã chặn thông báo của trang này. Mở cài đặt trang web của trình duyệt để cho phép lại."
            : "Hiện ngay cả khi tab đang đóng.";

  return (
    <SettingRow
      id="push-label"
      title="Thông báo trình duyệt"
      value={state === "on" || state === "off" ? "Khi quán xác nhận, từ chối hoặc nhắc giờ đặt. " + note : note}
      action={
        <Switch
          aria-labelledby="push-label"
          checked={state === "on"}
          disabled={busy || (state !== "on" && state !== "off")}
          onCheckedChange={(on) => void (on ? enable() : disable())}
        />
      }
    >
      {feedback && <Notice tone={feedback.tone === "error" ? "danger" : "success"}>{feedback.text}</Notice>}
    </SettingRow>
  );
}

function TelegramSetting() {
  const { authRequest, user, setUser } = useAuth();
  const [status, setStatus] = useState<TelegramStatus | null>(null);
  const [waitingUntil, setWaitingUntil] = useState<number | null>(null);
  const [busy, setBusy] = useState(false);
  const [feedback, setFeedback] = useState<Feedback>(null);

  const load = useCallback(
    () =>
      authRequest<TelegramStatus>("/me/telegram")
        .then((s) => {
          setStatus(s);
          return s;
        })
        .catch(() => null),
    [authRequest],
  );

  useEffect(() => {
    let cancelled = false;
    authRequest<TelegramStatus>("/me/telegram")
      .then((s) => !cancelled && setStatus(s))
      .catch(() => {});
    return () => {
      cancelled = true;
    };
  }, [authRequest]);

  // after opening the bot link: check every 3 seconds until linked or the code expires
  useEffect(() => {
    if (waitingUntil == null) return;
    const timer = setInterval(async () => {
      const s = await load();
      if (s?.linked || Date.now() > waitingUntil) {
        setWaitingUntil(null);
        if (s?.linked) {
          setFeedback({ tone: "success", text: "Đã liên kết Telegram." });
          // the account now carries the Telegram username
          authRequest<User>("/me")
            .then(setUser)
            .catch(() => user && setUser({ ...user, telegramLinked: true }));
        }
      }
    }, 3000);
    return () => clearInterval(timer);
  }, [waitingUntil, load, user, setUser, authRequest]);

  async function link() {
    setBusy(true);
    setFeedback(null);
    try {
      const { url, expiresAt } = await authRequest<{ url: string; expiresAt: string }>("/me/telegram/link", {
        method: "POST",
      });
      window.open(url, "_blank", "noopener");
      setWaitingUntil(Date.parse(expiresAt));
    } catch (err) {
      setFeedback({ tone: "error", text: err instanceof ApiError ? err.message : "Không tạo được liên kết" });
    } finally {
      setBusy(false);
    }
  }

  async function unlink() {
    setBusy(true);
    try {
      await authRequest("/me/telegram", { method: "DELETE" });
      await load();
      if (user) setUser({ ...user, telegramLinked: false, telegramUsername: null });
    } finally {
      setBusy(false);
    }
  }

  const linked = status?.configured && status.linked;
  const value = !status
    ? "Đang kiểm tra…"
    : !status.configured
      ? "Máy chủ chưa cấu hình bot Telegram."
      : linked
        ? user?.telegramUsername
          ? `@${user.telegramUsername}`
          : `Đã liên kết với bot @${status.botUsername}`
        : waitingUntil != null
          ? "Đang chờ bạn bấm Start trong Telegram…"
          : `Mở bot @${status.botUsername} và bấm Start. Liên kết có hiệu lực 15 phút.`;
  return (
    <SettingRow
      title={
        <>
          Telegram
          {status?.configured && (
            <StatusBadge
              status={linked ? { label: "Đã liên kết", variant: "success", dot: true } : { label: "Chưa liên kết", variant: "neutral", dot: true }}
            />
          )}
        </>
      }
      value={value}
      action={
        status?.configured &&
        (linked ? (
          <Button variant="link" loading={busy} onClick={() => void unlink()}>
            Hủy liên kết
          </Button>
        ) : (
          <Button variant="outline" loading={busy} onClick={() => void link()}>
            Liên kết Telegram
          </Button>
        ))
      }
    >
      {feedback && <Notice tone={feedback.tone === "error" ? "danger" : "success"}>{feedback.text}</Notice>}
    </SettingRow>
  );
}

/** base64url VAPID public key -> bytes for pushManager.subscribe */
function decodeKey(base64url: string): Uint8Array<ArrayBuffer> {
  const padded = (base64url + "=".repeat((4 - (base64url.length % 4)) % 4)).replace(/-/g, "+").replace(/_/g, "/");
  const raw = atob(padded);
  const out = new Uint8Array(new ArrayBuffer(raw.length));
  for (let i = 0; i < raw.length; i++) out[i] = raw.charCodeAt(i);
  return out;
}
