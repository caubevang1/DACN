"use client";

import { useSearchParams } from "next/navigation";
import { useEffect, useState } from "react";
import OwnerSubmitForm, { type SharedPost } from "@/components/owner/OwnerSubmitForm";
import { useAuth } from "@/lib/auth/AuthProvider";
import type { OwnedVenue } from "@/lib/types/owner";

const SHARE_CACHE = "share-target";

/** Reads what was shared (Cache Storage from sw.js, or query params from the fallback route). */
async function readShared(params: URLSearchParams): Promise<SharedPost & { lostFile: boolean }> {
  const fromQuery = { text: params.get("text") ?? "", url: params.get("url") ?? "", file: null, lostFile: params.get("lostFile") === "1" };
  if (fromQuery.text || fromQuery.url || fromQuery.lostFile || !("caches" in window)) return fromQuery;
  const cache = await caches.open(SHARE_CACHE);
  const meta = await cache.match("/shared/meta");
  if (!meta) return fromQuery;
  const { text, url } = (await meta.json()) as { text: string; url: string };
  const fileRes = await cache.match("/shared/file");
  let file: File | null = null;
  if (fileRes) {
    const blob = await fileRes.blob();
    file = new File([blob], decodeURIComponent(fileRes.headers.get("X-File-Name") ?? "anh.jpg"), { type: blob.type });
  }
  // read once: clear so an old share does not come back later
  await cache.delete("/shared/meta");
  await cache.delete("/shared/file");
  return { text, url, file, lostFile: false };
}

/** Share sheet landing page: pick the venue, check the content, send it as a new post. */
export default function OwnerShare() {
  const { authRequest } = useAuth();
  const params = useSearchParams();
  const [shared, setShared] = useState<(SharedPost & { lostFile: boolean }) | null>(null);
  const [venues, setVenues] = useState<OwnedVenue[] | null>(null);
  const [venueId, setVenueId] = useState<number | null>(null);

  useEffect(() => {
    readShared(new URLSearchParams(params.toString()))
      .then(setShared)
      .catch(() => setShared({ text: "", url: "", file: null, lostFile: false }));
  }, [params]);

  useEffect(() => {
    authRequest<OwnedVenue[]>("/owner/venues")
      .then((v) => {
        setVenues(v);
        if (v.length === 1) setVenueId(v[0].id);
      })
      .catch(() => setVenues([]));
  }, [authRequest]);

  if (!shared || !venues) return <p className="text-sm text-zinc-500">Đang tải…</p>;
  if (venues.length === 0) return <p className="text-sm text-zinc-500">Bạn chưa quản lý quán nào.</p>;

  return (
    <div className="flex max-w-2xl flex-col gap-4">
      {shared.lostFile && <p className="text-sm text-amber-700">Ảnh được chia sẻ chưa được giữ lại (ứng dụng vừa cài). Hãy chọn lại ảnh bên dưới.</p>}
      {venues.length > 1 && (
        <label className="flex flex-col gap-1.5 text-sm">
          <span className="font-medium">Gửi cho quán</span>
          <select
            className="rounded-lg border border-zinc-300 bg-transparent px-3 py-2 dark:border-zinc-700"
            value={venueId ?? ""}
            onChange={(e) => setVenueId(e.target.value ? Number(e.target.value) : null)}
          >
            <option value="">Chọn quán</option>
            {venues.map((v) => (
              <option key={v.id} value={v.id}>
                {v.name}
              </option>
            ))}
          </select>
        </label>
      )}
      {venueId != null ? (
        <OwnerSubmitForm key={venueId} venueId={venueId} initial={shared} />
      ) : (
        <p className="text-sm text-zinc-500">Chọn quán để gửi bài.</p>
      )}
    </div>
  );
}
