"use client";

import Link from "next/link";
import { useSearchParams } from "next/navigation";
import { useEffect, useState } from "react";
import { FormMessage, SubmitButton } from "@/components/auth/FormField";
import { ApiError, apiRequest } from "@/lib/api/client";
import { useAuth } from "@/lib/auth/AuthProvider";
import { REMOVAL_SCOPE_LABEL, type RemovalScope } from "@/lib/types/owner";
import type { VenueDetail, VenuePage, VenueSummary } from "@/lib/types/venue";

const inputClass = "rounded-lg border border-zinc-300 bg-transparent px-3 py-2 text-sm dark:border-zinc-700";
type Picked = Pick<VenueSummary, "id" | "slug" | "name" | "address"> & { hasOwner?: boolean };

/**
 * Claim a venue ({@code kind = "claim"}) or ask to take information down ({@code "removal"}).
 * The venue comes from ?venue=<slug> (link on the venue page) or from a name search.
 */
export default function RequestForm({ kind }: { kind: "claim" | "removal" }) {
  const { authRequest, user } = useAuth();
  const params = useSearchParams();
  const slug = params.get("venue");
  const [venue, setVenue] = useState<Picked | null>(null);
  const [query, setQuery] = useState("");
  const [results, setResults] = useState<VenueSummary[]>([]);
  const [pending, setPending] = useState(false);
  const [message, setMessage] = useState<{ tone: "error" | "success"; text: string } | null>(null);
  const [done, setDone] = useState(false);
  const [owner, setOwner] = useState(false);

  useEffect(() => {
    if (!slug) return;
    apiRequest<VenueDetail>(`/venues/${encodeURIComponent(slug)}`)
      .then((v) => setVenue({ id: v.id, slug: v.slug, name: v.name, address: v.address, hasOwner: v.hasOwner }))
      .catch(() => setMessage({ tone: "error", text: "Không tìm thấy quán" }));
  }, [slug]);

  useEffect(() => {
    if (!venue || kind !== "removal") return;
    authRequest<{ id: number }[]>("/owner/venues")
      .then((list) => setOwner(list.some((v) => v.id === venue.id)))
      .catch(() => {});
  }, [authRequest, venue, kind]);

  useEffect(() => {
    const q = query.trim();
    if (venue || q.length < 2) return;
    const timer = setTimeout(() => {
      apiRequest<VenuePage>(`/venues?q=${encodeURIComponent(q)}&size=8`)
        .then((page) => setResults(page.items))
        .catch(() => setResults([]));
    }, 300);
    return () => clearTimeout(timer);
  }, [query, venue]);

  // stale results are hidden rather than cleared in the effect
  const shownResults = venue || query.trim().length < 2 ? [] : results;

  async function handleSubmit(e: React.FormEvent<HTMLFormElement>) {
    e.preventDefault();
    if (!venue) return;
    const form = new FormData(e.currentTarget);
    const file = form.get("file");
    if (file instanceof File && file.size === 0) form.delete("file");
    if (file instanceof File && file.size > 10 * 1024 * 1024) {
      setMessage({ tone: "error", text: "Tệp lớn hơn 10 MB" });
      return;
    }
    setPending(true);
    setMessage(null);
    try {
      await authRequest(`/venues/${venue.id}/${kind === "claim" ? "claims" : "removal-requests"}`, { method: "POST", body: form });
      setDone(true);
    } catch (err) {
      setMessage({ tone: "error", text: err instanceof ApiError ? err.message : "Gửi thất bại, vui lòng thử lại" });
    } finally {
      setPending(false);
    }
  }

  if (done) {
    return (
      <div className="flex flex-col gap-3">
        <FormMessage tone="success">
          {kind === "claim"
            ? "Đã gửi yêu cầu nhận quán. Quản trị viên sẽ xem bằng chứng và báo kết quả qua thông báo và email."
            : "Đã gửi yêu cầu gỡ thông tin. Quản trị viên sẽ xử lý và báo kết quả cho bạn."}
        </FormMessage>
        <Link href="/owner" className="text-sm underline">
          Xem các yêu cầu của bạn
        </Link>
      </div>
    );
  }

  return (
    <div className="flex max-w-2xl flex-col gap-5">
      {message && <FormMessage tone={message.tone}>{message.text}</FormMessage>}

      {venue ? (
        <div className="flex items-start justify-between gap-3 rounded-xl border border-zinc-200 p-4 dark:border-zinc-800">
          <div>
            <p className="font-semibold">{venue.name}</p>
            {venue.address && <p className="text-sm text-zinc-500">{venue.address}</p>}
          </div>
          {!slug && (
            <button type="button" className="text-sm underline" onClick={() => setVenue(null)}>
              Chọn quán khác
            </button>
          )}
        </div>
      ) : (
        <label className="flex flex-col gap-1.5 text-sm">
          <span className="font-medium">Tìm quán</span>
          <input className={inputClass} value={query} onChange={(e) => setQuery(e.target.value)} placeholder="Tên quán, ví dụ: Lici" />
          {shownResults.length > 0 && (
            <ul className="divide-y divide-zinc-200 rounded-lg border border-zinc-200 dark:divide-zinc-800 dark:border-zinc-800">
              {shownResults.map((r) => (
                <li key={r.id}>
                  <button type="button" className="w-full px-3 py-2 text-left hover:bg-zinc-50 dark:hover:bg-zinc-900" onClick={() => setVenue(r)}>
                    <span className="font-medium">{r.name}</span>
                    {r.address && <span className="block text-xs text-zinc-500">{r.address}</span>}
                  </button>
                </li>
              ))}
            </ul>
          )}
        </label>
      )}

      {venue && kind === "claim" && venue.hasOwner && (
        <FormMessage tone="error">Quán này đã có chủ xác nhận. Nếu đây là nhầm lẫn, hãy gửi yêu cầu gỡ thông tin hoặc liên hệ quản trị viên.</FormMessage>
      )}

      {venue && !(kind === "claim" && venue.hasOwner) && (
        <form onSubmit={handleSubmit} className="flex flex-col gap-4" noValidate>
          {kind === "removal" && (
            <>
              <label className="flex flex-col gap-1.5 text-sm">
                <span className="font-medium">Cần gỡ</span>
                <select name="scope" className={inputClass} defaultValue="PRICE_LIST" disabled={pending}>
                  {(Object.keys(REMOVAL_SCOPE_LABEL) as RemovalScope[]).map((s) => (
                    <option key={s} value={s}>
                      {REMOVAL_SCOPE_LABEL[s]}
                    </option>
                  ))}
                </select>
              </label>
              <label className="flex flex-col gap-1.5 text-sm">
                <span className="font-medium">Lý do</span>
                <textarea name="reason" rows={4} maxLength={2000} required className={inputClass} disabled={pending} />
              </label>
            </>
          )}
          {kind === "claim" && (
            <label className="flex flex-col gap-1.5 text-sm">
              <span className="font-medium">Lời nhắn cho quản trị viên (không bắt buộc)</span>
              <textarea name="message" rows={3} maxLength={1000} className={inputClass} disabled={pending} placeholder="Số điện thoại liên hệ, chức vụ của bạn ở quán…" />
            </label>
          )}
          {!(kind === "removal" && owner) && (
            <label className="flex flex-col gap-1.5 text-sm">
              <span className="font-medium">Bằng chứng {kind === "removal" ? "bạn là chủ hoặc đại diện của quán" : "sở hữu quán"}</span>
              <input name="file" type="file" accept="image/jpeg,image/png,image/webp,application/pdf" required className="text-sm" disabled={pending} />
              <span className="text-xs text-zinc-500">
                Ảnh hoặc PDF tối đa 10 MB: giấy đăng ký kinh doanh, ảnh chụp tin nhắn từ fanpage chính thức của quán… Chỉ quản trị viên xem được tệp này.
              </span>
            </label>
          )}
          <div>
            <SubmitButton pending={pending}>{kind === "claim" ? "Gửi yêu cầu nhận quán" : "Gửi yêu cầu gỡ"}</SubmitButton>
          </div>
          {user && <p className="text-xs text-zinc-500">Kết quả được gửi tới {user.email}.</p>}
        </form>
      )}
    </div>
  );
}
