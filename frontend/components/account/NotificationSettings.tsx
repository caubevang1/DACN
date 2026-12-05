"use client";

import { useCallback, useEffect, useRef, useState } from "react";
import { FormMessage } from "@/components/auth/FormField";
import { ApiError, apiRequest } from "@/lib/api/client";
import { useAuth } from "@/lib/auth/AuthProvider";
import { currentPushSubscription, subscriptionBody, subscriptionPath } from "@/lib/push";
import type { TelegramStatus } from "@/lib/types/booking";

const btn =
  "self-start rounded-lg px-4 py-2 text-sm font-semibold disabled:opacity-50 bg-zinc-900 text-white hover:bg-zinc-700 dark:bg-zinc-100 dark:text-zinc-900";
const quiet = "self-start text-sm text-zinc-500 underline disabled:opacity-50";

type Feedback = { tone: "error" | "success"; text: string } | null;

/** Notification channels besides in-app and email: Web Push on this browser, Telegram. */
export default function NotificationSettings() {
  return (
    <section className="flex flex-col gap-6" aria-labelledby="channels-heading">
      <div>
        <h2 id="channels-heading" className="text-lg font-semibold">
          Nhận thông báo
        </h2>
        <p className="text-sm text-zinc-500">
          Thông báo luôn có trong mục chuông và email. Bật thêm thông báo đẩy hoặc Telegram để biết ngay khi có đơn đặt
          phòng.
        </p>
      </div>
      <PushSetting />
      <TelegramSetting />
    </section>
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

  return (
    <div className="flex flex-col gap-2 rounded-xl border border-zinc-200 p-4 dark:border-zinc-800">
      <h3 className="font-medium">Thông báo đẩy trên trình duyệt này</h3>
      {state === "loading" && <p className="text-sm text-zinc-500">Đang kiểm tra…</p>}
      {state === "unsupported" && (
        <p className="text-sm text-zinc-500">
          Trình duyệt này chưa hỗ trợ thông báo đẩy. Trên iPhone, hãy mở trang bằng Safari, chọn Chia sẻ → Thêm vào
          Màn hình chính, rồi mở ứng dụng từ màn hình chính. Bạn cũng có thể dùng Telegram.
        </p>
      )}
      {state === "off-server" && <p className="text-sm text-zinc-500">Máy chủ chưa bật thông báo đẩy.</p>}
      {state === "denied" && (
        <p className="text-sm text-zinc-500">
          Bạn đã chặn thông báo của trang này. Mở cài đặt trang web của trình duyệt để cho phép lại.
        </p>
      )}
      {state === "off" && (
        <button type="button" disabled={busy} onClick={() => void enable()} className={btn}>
          Bật thông báo đẩy
        </button>
      )}
      {state === "on" && (
        <>
          <p className="text-sm text-emerald-700 dark:text-emerald-400">Đang bật.</p>
          <button type="button" disabled={busy} onClick={() => void disable()} className={quiet}>
            Tắt trên trình duyệt này
          </button>
        </>
      )}
      {feedback && <FormMessage tone={feedback.tone}>{feedback.text}</FormMessage>}
    </div>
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
          if (user) setUser({ ...user, telegramLinked: true });
        }
      }
    }, 3000);
    return () => clearInterval(timer);
  }, [waitingUntil, load, user, setUser]);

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
      if (user) setUser({ ...user, telegramLinked: false });
    } finally {
      setBusy(false);
    }
  }

  return (
    <div className="flex flex-col gap-2 rounded-xl border border-zinc-200 p-4 dark:border-zinc-800">
      <h3 className="font-medium">Telegram</h3>
      {!status && <p className="text-sm text-zinc-500">Đang kiểm tra…</p>}
      {status && !status.configured && <p className="text-sm text-zinc-500">Máy chủ chưa cấu hình bot Telegram.</p>}
      {status?.configured && status.linked && (
        <>
          <p className="text-sm text-emerald-700 dark:text-emerald-400">
            Đã liên kết với bot @{status.botUsername}.
          </p>
          <button type="button" disabled={busy} onClick={() => void unlink()} className={quiet}>
            Hủy liên kết
          </button>
        </>
      )}
      {status?.configured && !status.linked && (
        <>
          <p className="text-sm text-zinc-500">
            Bấm nút bên dưới, Telegram sẽ mở bot @{status.botUsername}; bấm <strong>Start</strong> trong Telegram để
            hoàn tất. Liên kết có hiệu lực 15 phút.
          </p>
          <button type="button" disabled={busy} onClick={() => void link()} className={btn}>
            Kết nối Telegram
          </button>
          {waitingUntil != null && <p className="text-sm text-zinc-500">Đang chờ bạn bấm Start trong Telegram…</p>}
        </>
      )}
      {feedback && <FormMessage tone={feedback.tone}>{feedback.text}</FormMessage>}
    </div>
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
