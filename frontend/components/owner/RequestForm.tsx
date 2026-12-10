"use client";

import { CircleCheckBig } from "lucide-react";
import Link from "next/link";
import { useSearchParams } from "next/navigation";
import { useCallback, useEffect, useState } from "react";
import { EmptyState } from "@/components/common/EmptyState";
import { Field } from "@/components/common/Field";
import { MultiFileDrop, tooBig } from "@/components/common/MultiFileDrop";
import { Notice } from "@/components/common/Notice";
import { VenueCombobox, type VenueOption } from "@/components/common/VenueCombobox";
import { VenueThumb } from "@/components/common/VenueThumb";
import { Badge } from "@/components/ui/badge";
import { Button } from "@/components/ui/button";
import { Textarea } from "@/components/ui/textarea";
import { ApiError, apiRequest } from "@/lib/api/client";
import { useAuth } from "@/lib/auth/AuthProvider";
import type { ClaimRole, RemovalScope } from "@/lib/types/owner";
import { REMOVAL_SCOPE_LABEL } from "@/lib/types/owner";
import type { VenueDetail, VenuePage } from "@/lib/types/venue";
import { cn } from "@/lib/utils";

const MAX_FILES = 5;
const EVIDENCE_TYPES = "image/jpeg,image/png,image/webp,application/pdf";

type Kind = "claim" | "removal";
type Picked = VenueOption & { hasOwner: boolean };

const ownerBadge = (hasOwner: boolean) => (hasOwner ? <Badge variant="neutral">Đã có chủ</Badge> : <Badge variant="outline">Chưa có chủ</Badge>);

const ROLES: { value: ClaimRole; title: string; hint: string }[] = [
  { value: "OWNER", title: "Tôi là chủ quán", hint: "Đứng tên giấy phép kinh doanh" },
  { value: "MANAGER", title: "Tôi là quản lý", hint: "Được chủ quán giao quản lý" },
  { value: "FANPAGE", title: "Tôi quản trị fanpage", hint: "Có quyền quản trị trang Facebook của quán" },
  { value: "OTHER", title: "Lý do khác", hint: "Ghi rõ trong lời nhắn" },
];

const SCOPE_HINT: Record<RemovalScope, string> = {
  VENUE: "Quán không muốn xuất hiện trên Music Box",
  PRICE_LIST: "Bảng giá đang hiển thị sai hoặc đã cũ",
  EVENTS: "Ưu đãi, sự kiện không còn đúng",
  OTHER: "Ghi rõ trong lý do",
};

const COPY: Record<Kind, { pick: string; why: string; submit: string; done: string }> = {
  claim: {
    pick: "Quán nào là của bạn?",
    why: "Vì sao bạn quản lý quán này?",
    submit: "Gửi yêu cầu",
    done: "Quản trị viên sẽ xem minh chứng và báo kết quả qua thông báo và email.",
  },
  removal: {
    pick: "Thông tin của quán nào cần gỡ?",
    why: "Cần gỡ thông tin gì?",
    submit: "Gửi yêu cầu gỡ",
    done: "Quản trị viên sẽ xử lý và báo kết quả cho bạn.",
  },
};

/**
 * Claim a venue ({@code kind = "claim"}) or ask to take information down ({@code "removal"}) in two steps: the venue,
 * then the details and evidence. The venue comes from ?venue=<slug> (link on the venue page) or from a name search.
 */
export default function RequestForm({ kind }: { kind: Kind }) {
  const { authRequest, user } = useAuth();
  const params = useSearchParams();
  const slug = params.get("venue");
  const [venue, setVenue] = useState<Picked | null>(null);
  const [step, setStep] = useState<1 | 2>(1);
  const [role, setRole] = useState<ClaimRole | null>(null);
  const [scope, setScope] = useState<RemovalScope>("PRICE_LIST");
  const [text, setText] = useState("");
  const [files, setFiles] = useState<File[]>([]);
  const [progress, setProgress] = useState<number | null>(null);
  const [pending, setPending] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [done, setDone] = useState(false);
  const [owner, setOwner] = useState(false);
  const copy = COPY[kind];

  useEffect(() => {
    if (!slug) return;
    apiRequest<VenueDetail>(`/venues/${encodeURIComponent(slug)}`)
      .then((v) => {
        setVenue({ id: v.id, name: v.name, detail: v.address, hasOwner: v.hasOwner, badge: ownerBadge(v.hasOwner) });
        setStep(2);
      })
      .catch(() => setError("Không tìm thấy quán"));
  }, [slug]);

  useEffect(() => {
    if (!venue || kind !== "removal") return;
    authRequest<{ id: number }[]>("/owner/venues")
      .then((list) => setOwner(list.some((v) => v.id === venue.id)))
      .catch(() => {});
  }, [authRequest, venue, kind]);

  const search = useCallback(
    (q: string) =>
      apiRequest<VenuePage>(`/venues?q=${encodeURIComponent(q)}&size=8`).then((page) =>
        page.items.map<Picked>((v) => ({ id: v.id, name: v.name, detail: v.address, hasOwner: v.hasOwner, badge: ownerBadge(v.hasOwner) })),
      ),
    [],
  );

  const needsFile = !(kind === "removal" && owner);
  const blocked = kind === "claim" && venue?.hasOwner;

  function validate(): string | null {
    if (kind === "claim" && !role) return "Chọn vai trò của bạn ở quán";
    if (kind === "claim" && role === "OTHER" && !text.trim()) return "Ghi rõ lý do trong lời nhắn";
    if (kind === "removal" && !text.trim()) return "Ghi rõ thông tin nào sai, hoặc vì sao cần gỡ";
    if (needsFile && files.length === 0) return "Đính kèm ít nhất một minh chứng (ảnh hoặc PDF)";
    if (tooBig(files)) return "Có tệp lớn hơn 10 MB, bỏ tệp đó rồi gửi lại";
    return null;
  }

  async function submit() {
    if (!venue || blocked) return;
    const problem = validate();
    if (problem) {
      setError(problem);
      return;
    }
    const form = new FormData();
    if (kind === "claim") {
      form.set("role", role!);
      if (text.trim()) form.set("message", text.trim());
    } else {
      form.set("scope", scope);
      form.set("reason", text.trim());
    }
    for (const f of files) form.append("file", f);
    setPending(true);
    setError(null);
    setProgress(files.length > 0 ? 0 : null);
    try {
      await authRequest(`/venues/${venue.id}/${kind === "claim" ? "claims" : "removal-requests"}`, {
        method: "POST",
        body: form,
        onUploadProgress: files.length > 0 ? setProgress : undefined,
      });
      setDone(true);
    } catch (err) {
      setError(err instanceof ApiError ? err.message : "Gửi thất bại, vui lòng thử lại");
    } finally {
      setPending(false);
      setProgress(null);
    }
  }

  const query = slug ? `?venue=${encodeURIComponent(slug)}` : "";

  return (
    <div className="flex flex-col gap-7 pb-28">
      <nav aria-label="Loại yêu cầu" className="flex gap-2">
        {(["claim", "removal"] as const).map((k) => (
          <Link
            key={k}
            href={`/owner/${k}${query}`}
            aria-current={k === kind ? "page" : undefined}
            className={cn(
              "flex h-10 items-center rounded-full border border-border-soft px-4 text-sm hover:border-foreground",
              k === kind && "border-2 border-foreground px-[15px] font-semibold",
            )}
          >
            {k === "claim" ? "Nhận quán" : "Yêu cầu gỡ thông tin"}
          </Link>
        ))}
      </nav>

      {done ? (
        <EmptyState
          icon={CircleCheckBig}
          title="Đã gửi yêu cầu"
          description={copy.done}
          action={
            <Link href="/owner" className="font-semibold underline underline-offset-2">
              Xem các yêu cầu của bạn
            </Link>
          }
        />
      ) : (
        <form
          onSubmit={(e) => {
            e.preventDefault();
            if (step === 1) {
              if (venue && !blocked) setStep(2);
            } else void submit();
          }}
          className="flex flex-col gap-7"
          noValidate
        >
          <div className="flex flex-col gap-2">
            <span className="text-sm text-text-secondary">Bước {step} trên 2</span>
            <h1 className="text-[28px] leading-[34px] font-semibold tracking-[-0.01em] md:text-[32px] md:leading-10">
              {step === 1 ? copy.pick : copy.why}
            </h1>
            {step === 2 && venue && (
              <div className="mt-2 flex items-center gap-3 rounded-[14px] border border-divider px-4 py-3">
                <VenueThumb name={venue.name} className="size-12 rounded-[10px] text-[15px]" />
                <div className="flex min-w-0 flex-1 flex-col">
                  <b className="truncate font-semibold">{venue.name}</b>
                  <span className="truncate text-sm text-text-secondary">
                    {venue.detail ?? "Chưa có địa chỉ"} · {venue.hasOwner ? "đã có chủ quán" : "chưa có chủ quán"}
                  </span>
                </div>
                {!slug && (
                  <Button type="button" variant="link" size="sm" className="px-0" onClick={() => setStep(1)} disabled={pending}>
                    Đổi quán
                  </Button>
                )}
              </div>
            )}
          </div>

          {error && <Notice tone="danger">{error}</Notice>}

          {step === 1 ? (
            <>
              <Field label="Tên quán" htmlFor="request-venue">
                <VenueCombobox<Picked> id="request-venue" value={venue} onChange={setVenue} search={search} disabled={pending} />
              </Field>
              {blocked && (
                <Notice tone="warning">
                  Quán này đã có chủ xác nhận. Nếu đây là nhầm lẫn, hãy{" "}
                  <Link href="/owner/removal" className="font-medium underline">
                    gửi yêu cầu gỡ thông tin
                  </Link>{" "}
                  hoặc liên hệ quản trị viên.
                </Notice>
              )}
            </>
          ) : blocked ? (
            <Notice tone="warning">
              Quán này đã có chủ xác nhận. Nếu đây là nhầm lẫn, hãy{" "}
              <Link href={`/owner/removal${query}`} className="font-medium underline">
                gửi yêu cầu gỡ thông tin
              </Link>{" "}
              hoặc liên hệ quản trị viên.
            </Notice>
          ) : (
            <>
              <OptionCards
                label={kind === "claim" ? "Vai trò của bạn ở quán" : "Thông tin cần gỡ"}
                value={kind === "claim" ? role : scope}
                onChange={(v) => (kind === "claim" ? setRole(v as ClaimRole) : setScope(v as RemovalScope))}
                disabled={pending}
                options={
                  kind === "claim"
                    ? ROLES
                    : (Object.keys(REMOVAL_SCOPE_LABEL) as RemovalScope[]).map((s) => ({
                        value: s,
                        title: REMOVAL_SCOPE_LABEL[s],
                        hint: SCOPE_HINT[s],
                      }))
                }
              />
              <Field
                label={
                  kind === "claim" ? (
                    <>Lời nhắn cho quản trị viên {role !== "OTHER" && <span className="font-normal text-text-secondary">(không bắt buộc)</span>}</>
                  ) : (
                    "Lý do"
                  )
                }
                htmlFor="request-text"
              >
                <Textarea
                  id="request-text"
                  rows={3}
                  maxLength={kind === "claim" ? 1000 : 2000}
                  value={text}
                  onChange={(e) => setText(e.target.value)}
                  disabled={pending}
                  placeholder={kind === "claim" ? "Số điện thoại liên hệ, chức vụ của bạn ở quán…" : "Thông tin nào sai, hoặc vì sao cần gỡ…"}
                />
              </Field>
              {needsFile && (
                <div className="flex flex-col gap-3">
                  <div className="flex flex-col">
                    <b className="text-[17px] font-semibold">Minh chứng</b>
                    <span className="text-sm text-text-secondary">
                      {kind === "claim" ? "Giấy phép kinh doanh, ảnh trang quản trị fanpage…" : "Giấy tờ cho thấy bạn là chủ hoặc đại diện của quán."}{" "}
                      PDF, JPG, PNG · tối đa {MAX_FILES} tệp, mỗi tệp 10 MB. Chỉ quản trị viên xem được.
                    </span>
                  </div>
                  <MultiFileDrop
                    files={files}
                    onChange={setFiles}
                    max={MAX_FILES}
                    accept={EVIDENCE_TYPES}
                    label="tải tệp lên"
                    hint="Ảnh hoặc PDF"
                    disabled={pending}
                    progress={progress}
                  />
                </div>
              )}
            </>
          )}

          <div className="fixed inset-x-0 bottom-0 z-30 border-t border-divider bg-background max-md:bottom-16">
            <div className="h-1 bg-muted">
              <div className="h-full bg-foreground transition-[width]" style={{ width: step === 1 ? "50%" : "100%" }} />
            </div>
            <div className="mx-auto flex max-w-[1440px] items-center justify-between gap-4 px-5 py-4 md:px-12">
              {step === 2 && !slug ? (
                <Button type="button" variant="link" className="px-0" onClick={() => setStep(1)} disabled={pending}>
                  Quay lại
                </Button>
              ) : (
                <Button asChild variant="link" className="px-0">
                  <Link href="/owner">Hủy</Link>
                </Button>
              )}
              <div className="flex items-center gap-4">
                {step === 2 && user && <span className="text-sm text-text-secondary max-sm:hidden">Kết quả gửi tới {user.email}</span>}
                <Button type="submit" variant="tool" size="lg" loading={pending} disabled={!venue || !!blocked}>
                  {step === 1 ? "Tiếp tục" : copy.submit}
                </Button>
              </div>
            </div>
          </div>
        </form>
      )}
    </div>
  );
}

type Option = { value: string; title: string; hint: string };

/** Choice as large cards, two a row; the chosen one has a 2px dark border. */
function OptionCards({
  label,
  value,
  onChange,
  options,
  disabled,
}: {
  label: string;
  value: string | null;
  onChange: (v: string) => void;
  options: Option[];
  disabled: boolean;
}) {
  return (
    <div role="radiogroup" aria-label={label} className="grid gap-3 sm:grid-cols-2">
      {options.map((o) => {
        const on = o.value === value;
        return (
          <button
            key={o.value}
            type="button"
            role="radio"
            aria-checked={on}
            disabled={disabled}
            onClick={() => onChange(o.value)}
            className={cn(
              "flex cursor-pointer flex-col gap-1 rounded-card border border-border-soft px-5 py-4 text-left transition-colors hover:border-foreground disabled:cursor-default disabled:opacity-60",
              on && "border-2 border-foreground px-[19px] py-[15px]",
            )}
          >
            <b className="font-semibold">{o.title}</b>
            <span className="text-sm text-text-secondary">{o.hint}</span>
          </button>
        );
      })}
    </div>
  );
}
