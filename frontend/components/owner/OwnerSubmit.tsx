"use client";

import { FileImage, FileText, Inbox } from "lucide-react";
import Link from "next/link";
import { usePathname } from "next/navigation";
import { use, useEffect, useState } from "react";
import { EmptyState } from "@/components/common/EmptyState";
import { SkeletonRows } from "@/components/common/Loading";
import { StatusBadge } from "@/components/common/StatusBadge";
import { VenueThumb } from "@/components/common/VenueThumb";
import OwnerSubmitForm from "@/components/owner/OwnerSubmitForm";
import { useCurrentOwnerVenue } from "@/components/owner/useCurrentOwnerVenue";
import { useAuth } from "@/lib/auth/AuthProvider";
import type { SourceRow } from "@/lib/types/pipeline";
import { sourceOutcome } from "@/lib/ui/status";
import { relativeTime } from "@/lib/ui/time";

/** "Gửi bài mới": the form plus the owner's recent posts and what the system made of them. */
export default function OwnerSubmit({ params }: { params: Promise<{ id: string }> }) {
  const { id } = use(params);
  const { authRequest } = useAuth();
  const pathname = usePathname();
  const { current: venue } = useCurrentOwnerVenue(pathname);
  const [sources, setSources] = useState<SourceRow[] | null>(null);
  const [now, setNow] = useState(0);
  const [reload, setReload] = useState(0);

  const working = sources?.some((s) => s.jobStatus === "PENDING" || s.jobStatus === "RUNNING") ?? false;

  useEffect(() => {
    let cancelled = false;
    const load = () =>
      authRequest<{ items: SourceRow[] }>(`/owner/venues/${id}/sources`)
        .then((page) => {
          if (cancelled) return;
          setSources(page.items);
          setNow(Date.now());
        })
        .catch(() => !cancelled && setSources((s) => s ?? []));
    void load();
    const timer = working ? setInterval(load, 3000) : undefined;
    return () => {
      cancelled = true;
      if (timer) clearInterval(timer);
    };
  }, [authRequest, id, reload, working]);

  return (
    <div className="mx-auto flex w-full max-w-[1240px] flex-col gap-8">
      <div className="flex flex-col gap-1">
        <h1 className="text-[28px] leading-[34px] font-semibold tracking-[-0.01em] md:text-[32px] md:leading-[38px]">Bài đăng</h1>
        <p className="text-text-secondary">Dán bài khuyến mãi hoặc ảnh bảng giá. AI sẽ đọc và tạo thay đổi để bạn xác nhận.</p>
      </div>
      <div className="flex flex-wrap items-start gap-12">
        <section aria-labelledby="post-heading" className="min-w-0 flex-[1_1_520px] rounded-card border border-border-soft shadow-card">
          <div className="flex items-center gap-3 border-b border-divider px-6 py-5">
            <VenueThumb name={venue?.name ?? "Quán"} src={venue?.avatarUrl} className="size-11 rounded-xl text-sm" />
            <div className="flex min-w-0 flex-col">
              <b className="truncate font-semibold">{venue?.name ?? " "}</b>
              <h2 id="post-heading" className="text-sm text-text-secondary">
                Bài mới
              </h2>
            </div>
          </div>
          <OwnerSubmitForm venueId={id} onSubmitted={() => setReload((r) => r + 1)} footerClassName="flex justify-end px-6 pb-6" />
        </section>

        <section aria-labelledby="sent-heading" className="w-full min-w-0 lg:w-[440px] lg:flex-none">
          <div className="flex items-baseline justify-between gap-2 pb-2">
            <h2 id="sent-heading" className="text-[22px] leading-7 font-semibold">
              Bài đã gửi
            </h2>
            <span className="text-sm text-text-secondary">Mới nhất trước</span>
          </div>
          {sources === null ? (
            <SkeletonRows rows={3} />
          ) : sources.length === 0 ? (
            <EmptyState icon={Inbox} title="Chưa gửi bài nào" description="Bài bạn gửi và kết quả đọc bài sẽ hiện ở đây." />
          ) : (
            <ul>
              {sources.map((s) => {
                const Icon = s.hasFile ? FileImage : FileText;
                return (
                  <li key={s.id} className="flex items-start gap-3.5 border-b border-divider py-4 last:border-0">
                    <span className="flex size-[52px] shrink-0 items-center justify-center rounded-xl bg-muted text-text-secondary">
                      <Icon className="size-5" aria-hidden />
                    </span>
                    <div className="flex min-w-0 flex-1 flex-col gap-1">
                      <span className="line-clamp-2 font-medium">{s.preview ?? (s.hasFile ? "Ảnh" : "Bài đăng")}</span>
                      {s.jobStatus === "FAILED" ? (
                        <span className="text-sm text-destructive-foreground">Không đọc được, quản trị viên sẽ xem lại</span>
                      ) : (
                        <span className="text-sm text-text-secondary tabular-nums">
                          {now ? relativeTime(s.collectedAt, now) : ""}
                          {s.fileCount > 0 && ` · ${s.fileCount} ảnh`}
                        </span>
                      )}
                      {s.pendingProposals > 0 && (
                        <Link href={`/owner/venues/${id}/confirm`} className="self-start text-sm font-semibold underline underline-offset-2">
                          Xác nhận {s.pendingProposals} thay đổi
                        </Link>
                      )}
                    </div>
                    <StatusBadge status={sourceOutcome(s)} className="shrink-0" />
                  </li>
                );
              })}
            </ul>
          )}
        </section>
      </div>
    </div>
  );
}
