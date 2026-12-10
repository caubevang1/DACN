"use client";

import { ExternalLink, MapPinned, X } from "lucide-react";
import Link from "next/link";
import { useRouter } from "next/navigation";
import { useEffect, useState } from "react";
import { toast } from "sonner";
import JobTrigger from "@/components/admin/JobTrigger";
import { AvatarField } from "@/components/common/AvatarField";
import { EditorCard } from "@/components/common/EditorCard";
import { Field, FormField } from "@/components/common/Field";
import { Notice } from "@/components/common/Notice";
import { StatusBadge } from "@/components/common/StatusBadge";
import { LazyPinMap } from "@/components/map/lazy";
import { Badge } from "@/components/ui/badge";
import { Button } from "@/components/ui/button";
import { Select, SelectContent, SelectItem, SelectTrigger, SelectValue } from "@/components/ui/select";
import { toSaveError, type SaveError } from "@/lib/api/saveError";
import { useAuth } from "@/lib/auth/AuthProvider";
import { type ChainOption, HANOI_BOUNDS, type VenueEditView, type VenueFormBody, type VenueStatus } from "@/lib/types/admin";
import { venueRecordStatus } from "@/lib/ui/status";

/** Maps backend cross-field errors (e.g. coordinatesInHanoi) to form fields. */
const FIELD_ALIAS: Record<string, string> = {
  coordinatesPaired: "lat",
  coordinatesInHanoi: "lat",
  phoneValid: "phone",
  minBookingStep: "minBookingMinutes",
};

const NO_CHAIN = "__none";
const EDITABLE_STATUS: VenueStatus[] = ["ACTIVE", "HIDDEN", "CLOSED"];

/** Initial values of the controlled fields (selects and coordinates). */
function initial(venue?: VenueEditView) {
  return {
    lat: venue?.lat != null ? String(venue.lat) : "",
    lng: venue?.lng != null ? String(venue.lng) : "",
    chain: venue?.chainSlug ?? NO_CHAIN,
    minBooking: String(venue?.minBookingMinutes ?? 60),
    status: (venue == null || venue.status === "MERGED" ? "ACTIVE" : venue.status) as string,
  };
}

/** Admin form for a venue's info and location; creates the venue when none is given. */
export default function VenueEditor({ venue }: { venue?: VenueEditView }) {
  const { authRequest } = useAuth();
  const router = useRouter();
  const [chains, setChains] = useState<ChainOption[]>([]);
  const version = venue?.dataVersion;
  const [values, setValues] = useState(() => initial(venue));
  const [pending, setPending] = useState(false);
  const [error, setError] = useState<SaveError | null>(null);
  const merged = venue?.status === "MERGED";
  const locked = pending || merged;
  const fieldErrors = error?.fields ?? {};

  useEffect(() => {
    authRequest<ChainOption[]>("/admin/chains")
      .then(setChains)
      .catch(() => {});
  }, [authRequest]);

  const set = (patch: Partial<ReturnType<typeof initial>>) => {
    setValues((v) => ({ ...v, ...patch }));
  };

  const latNum = parseCoord(values.lat);
  const lngNum = parseCoord(values.lng);
  const outside =
    latNum != null &&
    lngNum != null &&
    (latNum < HANOI_BOUNDS.latMin || latNum > HANOI_BOUNDS.latMax || lngNum < HANOI_BOUNDS.lngMin || lngNum > HANOI_BOUNDS.lngMax);
  const pinned = latNum != null && lngNum != null && !outside;

  async function handleSubmit(e: React.FormEvent<HTMLFormElement>) {
    e.preventDefault();
    const data = new FormData(e.currentTarget);
    const text = (k: string) => {
      const v = String(data.get(k) ?? "").trim();
      return v === "" ? null : v;
    };
    const body: VenueFormBody = {
      name: text("name") ?? "",
      address: text("address"),
      ward: text("ward"),
      lat: latNum,
      lng: lngNum,
      phone: text("phone"),
      chainSlug: values.chain === NO_CHAIN ? null : values.chain,
      fanpageUrl: text("fanpageUrl"),
      minBookingMinutes: Number(values.minBooking),
    };
    if (venue) {
      body.status = values.status as VenueFormBody["status"];
      body.dataVersion = version;
    }

    setPending(true);
    setError(null);
    try {
      if (venue) {
        await authRequest<VenueEditView>(`/admin/venues/${venue.id}`, {
          method: "PUT",
          body,
        });
        toast.success("Đã lưu quán.");
      } else {
        await authRequest<VenueEditView>("/admin/venues", {
          method: "POST",
          body,
        });
        toast.success("Đã thêm quán.");
      }
      router.push("/admin/venues");
    } catch (err) {
      const saveError = toSaveError(err);
      const mapped: Record<string, string> = {};
      for (const [k, v] of Object.entries(saveError.fields)) mapped[FIELD_ALIAS[k] ?? k] ??= v;
      setError({ ...saveError, fields: mapped });
    } finally {
      setPending(false);
    }
  }

  // the card-level message only when no field shows the error itself
  const cardError = error && Object.keys(error.fields).length === 0 ? error : null;

  return (
    <form onSubmit={handleSubmit} className="flex flex-wrap items-start gap-5" noValidate>
      <EditorCard
        id="info"
        title="Thông tin quán"
        actions={
          venue && (
            <Button asChild variant="ghost" size="sm">
              <Link href={`/venues/${venue.slug}`} target="_blank">
                Xem trang quán
                <ExternalLink aria-hidden />
              </Link>
            </Button>
          )
        }
        error={cardError}
        className="min-w-0 flex-[1_1_420px]"
        bodyClassName="grid grid-cols-2 gap-4"
        footer={
          <>
            {venue && !merged && (
              <JobTrigger
                path={`/admin/venues/${venue.id}/geocode`}
                label="Chuẩn hóa địa chỉ"
                done="Đang tìm tọa độ, kết quả sẽ thành một đề xuất."
                icon={<MapPinned aria-hidden />}
                className="mr-auto"
              />
            )}
            <Button asChild variant="ghost" size="sm">
              <Link href="/admin/venues">Hủy</Link>
            </Button>
            <Button type="submit" size="sm" loading={pending} disabled={merged}>
              {venue ? "Lưu thay đổi" : "Thêm quán"}
            </Button>
          </>
        }
      >
        {merged && (
          <Notice tone="warning" className="col-span-2">
            Quán đã được gộp vào quán khác nên không sửa được.
          </Notice>
        )}
        {venue && !merged && <AvatarField path={`/admin/venues/${venue.id}/avatar`} name={venue.name} initial={venue.avatar} disabled={pending} />}
        <FormField
          label="Tên quán"
          name="name"
          className="col-span-2"
          defaultValue={venue?.name}
          required
          maxLength={200}
          disabled={locked}
          error={fieldErrors.name}
        />
        <FormField
          label="Địa chỉ"
          name="address"
          className="col-span-2"
          defaultValue={venue?.address ?? ""}
          maxLength={300}
          disabled={locked}
          error={fieldErrors.address}
          hint={venue ? "Lưu địa chỉ trước rồi bấm “Chuẩn hóa địa chỉ” để tìm tọa độ." : undefined}
        />
        <FormField
          label="Phường"
          name="ward"
          className="col-span-2 sm:col-span-1"
          defaultValue={venue?.ward ?? ""}
          maxLength={100}
          disabled={locked}
          error={fieldErrors.ward}
        />
        <FormField
          label="Số điện thoại"
          name="phone"
          type="tel"
          inputMode="tel"
          className="col-span-2 sm:col-span-1"
          defaultValue={venue?.phone ?? ""}
          disabled={locked}
          error={fieldErrors.phone}
        />
        <Field label="Chuỗi" htmlFor="chainSlug" error={fieldErrors.chainSlug} className="col-span-2 sm:col-span-1">
          <Select value={values.chain} onValueChange={(chain) => set({ chain })} disabled={locked}>
            <SelectTrigger id="chainSlug" className="w-full">
              <SelectValue />
            </SelectTrigger>
            <SelectContent>
              <SelectItem value={NO_CHAIN}>Không thuộc chuỗi</SelectItem>
              {venue?.chainSlug && !chains.some((c) => c.slug === venue.chainSlug) && (
                <SelectItem value={venue.chainSlug}>{venue.chainSlug}</SelectItem>
              )}
              {chains.map((c) => (
                <SelectItem key={c.slug} value={c.slug}>
                  {c.name}
                </SelectItem>
              ))}
            </SelectContent>
          </Select>
        </Field>
        <Field label="Đặt tối thiểu" htmlFor="minBookingMinutes" error={fieldErrors.minBookingMinutes} className="col-span-2 sm:col-span-1">
          <Select value={values.minBooking} onValueChange={(minBooking) => set({ minBooking })} disabled={locked}>
            <SelectTrigger id="minBookingMinutes" className="w-full">
              <SelectValue />
            </SelectTrigger>
            <SelectContent>
              {[30, 60, 90, 120, 180].map((m) => (
                <SelectItem key={m} value={String(m)}>
                  {m} phút
                </SelectItem>
              ))}
            </SelectContent>
          </Select>
        </Field>
        <FormField
          label="Fanpage"
          name="fanpageUrl"
          type="url"
          className="col-span-2"
          placeholder="https://facebook.com/…"
          defaultValue={venue?.fanpageUrl ?? ""}
          disabled={locked}
          error={fieldErrors.fanpageUrl}
        />
        {venue && (
          <Field label="Trạng thái" htmlFor="status" className="col-span-2">
            <Select value={values.status} onValueChange={(status) => set({ status })} disabled={locked}>
              <SelectTrigger id="status" className="w-full">
                <SelectValue />
              </SelectTrigger>
              <SelectContent>
                {EDITABLE_STATUS.map((s) => (
                  <SelectItem key={s} value={s}>
                    <StatusBadge status={venueRecordStatus(s)} />
                  </SelectItem>
                ))}
              </SelectContent>
            </Select>
          </Field>
        )}
      </EditorCard>

      <EditorCard
        id="location"
        title="Vị trí"
        actions={pinned ? <StatusBadge status={{ label: "Đã ghim", variant: "success", dot: true }} /> : <Badge variant="neutral">Chưa ghim</Badge>}
        className="min-w-0 flex-[1_1_460px] overflow-hidden"
        bodyClassName="p-0"
      >
        <div className="isolate h-[600px] max-md:h-80">
          <LazyPinMap
            lat={outside ? null : latNum}
            lng={outside ? null : lngNum}
            onPick={(a, b) => {
              if (!locked) set({ lat: String(a), lng: String(b) });
            }}
          />
        </div>
        <div className="grid grid-cols-[1fr_1fr_auto] items-start gap-3 border-t px-5 py-4">
          <FormField
            label="Vĩ độ"
            name="lat"
            inputMode="decimal"
            className="[&_input]:h-8 [&_input]:tabular-nums"
            value={values.lat}
            onChange={(e) => set({ lat: e.target.value })}
            placeholder="21.0285"
            disabled={locked}
            error={fieldErrors.lat}
          />
          <FormField
            label="Kinh độ"
            name="lng"
            inputMode="decimal"
            className="[&_input]:h-8 [&_input]:tabular-nums"
            value={values.lng}
            onChange={(e) => set({ lng: e.target.value })}
            placeholder="105.8542"
            disabled={locked}
          />
          {(values.lat || values.lng) && !merged ? (
            <Button
              type="button"
              variant="ghost"
              size="icon-sm"
              className="mt-[26px]"
              aria-label="Xóa tọa độ"
              onClick={() => set({ lat: "", lng: "" })}
            >
              <X aria-hidden />
            </Button>
          ) : (
            <span />
          )}
          <p className={`col-span-3 text-xs ${outside ? "text-destructive-foreground" : "text-muted-foreground"}`}>
            {outside
              ? "Tọa độ nằm ngoài Hà Nội, kiểm tra lại thứ tự vĩ độ, kinh độ."
              : "Bấm lên bản đồ hoặc kéo ghim để chỉnh vị trí, hoặc dán tọa độ từ Google Maps."}
          </p>
        </div>
      </EditorCard>
    </form>
  );
}

function parseCoord(v: string): number | null {
  const n = Number(v.trim().replace(",", "."));
  return v.trim() === "" || Number.isNaN(n) ? null : n;
}
