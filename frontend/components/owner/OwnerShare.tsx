"use client";

import { Store } from "lucide-react";
import { useSearchParams } from "next/navigation";
import { useEffect, useState } from "react";
import { EmptyState } from "@/components/common/EmptyState";
import { Field } from "@/components/common/Field";
import { Loading } from "@/components/common/Loading";
import { Notice } from "@/components/common/Notice";
import OwnerSubmitForm, { type SharedPost } from "@/components/owner/OwnerSubmitForm";
import { Select, SelectContent, SelectItem, SelectTrigger, SelectValue } from "@/components/ui/select";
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

  if (!shared || !venues) return <Loading />;
  if (venues.length === 0)
    return (
      <EmptyState
        icon={Store}
        title="Bạn chưa quản lý quán nào"
        description="Gửi yêu cầu nhận quán trước, rồi chia sẻ bài từ fanpage vào đây."
        className="rounded-lg border bg-card"
      />
    );

  return (
    <div className="flex flex-col gap-4">
      {shared.lostFile && <Notice tone="warning">Ảnh được chia sẻ chưa được giữ lại (ứng dụng vừa cài). Hãy chọn lại ảnh bên dưới.</Notice>}
      <section className="rounded-lg border bg-card">
        {venues.length > 1 && (
          <div className="border-b px-5 py-4">
            <Field label="Gửi cho quán" htmlFor="share-venue">
              <Select value={venueId != null ? String(venueId) : undefined} onValueChange={(v) => setVenueId(Number(v))}>
                <SelectTrigger id="share-venue" className="w-full">
                  <SelectValue placeholder="Chọn quán" />
                </SelectTrigger>
                <SelectContent>
                  {venues.map((v) => (
                    <SelectItem key={v.id} value={String(v.id)}>
                      {v.name}
                    </SelectItem>
                  ))}
                </SelectContent>
              </Select>
            </Field>
          </div>
        )}
        {venueId != null ? (
          <OwnerSubmitForm
            key={venueId}
            venueId={venueId}
            initial={shared}
            footerClassName="flex justify-end rounded-b-lg border-t bg-background px-5 py-3"
          />
        ) : (
          <p className="px-5 py-6 text-[13px] text-muted-foreground">Chọn quán để gửi bài.</p>
        )}
      </section>
    </div>
  );
}
