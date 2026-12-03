"use client";

import Link from "next/link";
import { useRouter } from "next/navigation";
import { useEffect, useState } from "react";
import JobTrigger from "@/components/admin/JobTrigger";
import LazyPinMap from "@/components/admin/LazyPinMap";
import FormField, { FormMessage, SubmitButton } from "@/components/auth/FormField";
import { ApiError } from "@/lib/api/client";
import { useAuth } from "@/lib/auth/AuthProvider";
import { type ChainOption, HANOI_BOUNDS, STATUS_LABEL, type VenueEditView, type VenueFormBody } from "@/lib/types/admin";

/** Maps backend cross-field errors (e.g. coordinatesInHanoi) to form fields. */
const FIELD_ALIAS: Record<string, string> = {
  coordinatesPaired: "lat",
  coordinatesInHanoi: "lat",
  phoneValid: "phone",
  minBookingStep: "minBookingMinutes",
};

const selectClass =
  "rounded-lg border border-zinc-300 bg-transparent px-3 py-2 text-sm outline-none focus:border-zinc-900 dark:border-zinc-700 dark:focus:border-zinc-100";

/**
 * Venue info form. {@code owner} mode (owner portal): saves through /owner, hides the admin-only
 * fields (chain, fanpage, status) and stays on the page after saving.
 */
export default function VenueEditor({
  venue,
  owner = false,
  onSaved,
}: {
  venue?: VenueEditView;
  owner?: boolean;
  onSaved?: (v: VenueEditView) => void;
}) {
  const { authRequest } = useAuth();
  const router = useRouter();
  const [chains, setChains] = useState<ChainOption[]>([]);
  const [version, setVersion] = useState(venue?.dataVersion);
  const [saved, setSaved] = useState(false);
  const [lat, setLat] = useState(venue?.lat != null ? String(venue.lat) : "");
  const [lng, setLng] = useState(venue?.lng != null ? String(venue.lng) : "");
  const [pending, setPending] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [fieldErrors, setFieldErrors] = useState<Record<string, string>>({});
  const merged = venue?.status === "MERGED";

  useEffect(() => {
    if (!owner) authRequest<ChainOption[]>("/admin/chains").then(setChains).catch(() => {});
  }, [authRequest, owner]);

  const latNum = parseCoord(lat);
  const lngNum = parseCoord(lng);
  const outside =
    latNum != null &&
    lngNum != null &&
    (latNum < HANOI_BOUNDS.latMin || latNum > HANOI_BOUNDS.latMax || lngNum < HANOI_BOUNDS.lngMin || lngNum > HANOI_BOUNDS.lngMax);

  async function handleSubmit(e: React.FormEvent<HTMLFormElement>) {
    e.preventDefault();
    const form = new FormData(e.currentTarget);
    const text = (k: string) => {
      const v = String(form.get(k) ?? "").trim();
      return v === "" ? null : v;
    };
    const body: VenueFormBody = {
      name: text("name") ?? "",
      address: text("address"),
      ward: text("ward"),
      lat: latNum,
      lng: lngNum,
      phone: text("phone"),
      chainSlug: text("chainSlug"),
      fanpageUrl: text("fanpageUrl"),
      minBookingMinutes: Number(form.get("minBookingMinutes") ?? 60),
    };
    if (venue) {
      body.status = owner ? undefined : (form.get("status") as VenueFormBody["status"]);
      body.dataVersion = version;
    }

    setPending(true);
    setError(null);
    setSaved(false);
    setFieldErrors({});
    try {
      if (owner && venue) {
        const updated = await authRequest<VenueEditView>(`/owner/venues/${venue.id}/info`, { method: "PUT", body });
        setVersion(updated.dataVersion);
        setSaved(true);
        setPending(false);
        onSaved?.(updated);
        return;
      }
      if (venue) {
        await authRequest<VenueEditView>(`/admin/venues/${venue.id}`, { method: "PUT", body });
      } else {
        await authRequest<VenueEditView>("/admin/venues", { method: "POST", body });
      }
      router.push("/admin/venues");
    } catch (err) {
      setPending(false);
      if (!(err instanceof ApiError)) {
        setError("Lưu thất bại, vui lòng thử lại");
        return;
      }
      const mapped: Record<string, string> = {};
      for (const [k, v] of Object.entries(err.fieldErrors)) mapped[FIELD_ALIAS[k] ?? k] ??= v;
      setFieldErrors(mapped);
      if (Object.keys(mapped).length === 0) setError(err.message);
    }
  }

  return (
    <form onSubmit={handleSubmit} className="grid gap-6 lg:grid-cols-2" noValidate>
      <div className="flex flex-col gap-4">
        {error && <FormMessage tone="error">{error}</FormMessage>}
        {saved && <FormMessage tone="success">Đã lưu. Thông tin mới hiển thị ngay trên trang quán.</FormMessage>}
        {merged && <FormMessage tone="error">Quán đã được gộp vào quán khác nên không sửa được.</FormMessage>}
        <FormField label="Tên quán" name="name" defaultValue={venue?.name} required maxLength={200} disabled={pending || merged} error={fieldErrors.name} />
        <FormField label="Địa chỉ" name="address" defaultValue={venue?.address ?? ""} maxLength={300} disabled={pending || merged} error={fieldErrors.address} />
        <div className="grid grid-cols-2 gap-3">
          <FormField label="Phường" name="ward" defaultValue={venue?.ward ?? ""} maxLength={100} disabled={pending || merged} error={fieldErrors.ward} />
          <FormField label="Số điện thoại" name="phone" type="tel" defaultValue={venue?.phone ?? ""} disabled={pending || merged} error={fieldErrors.phone} />
        </div>
        {!owner && (
        <label className="flex flex-col gap-1.5 text-sm">
          <span className="font-medium">Chuỗi</span>
          <select name="chainSlug" defaultValue={venue?.chainSlug ?? ""} disabled={pending || merged} className={selectClass}>
            <option value="">Không thuộc chuỗi</option>
            {venue?.chainSlug && !chains.some((c) => c.slug === venue.chainSlug) && (
              <option value={venue.chainSlug}>{venue.chainSlug}</option>
            )}
            {chains.map((c) => (
              <option key={c.slug} value={c.slug}>
                {c.name}
              </option>
            ))}
          </select>
          {fieldErrors.chainSlug && <span className="text-red-600">{fieldErrors.chainSlug}</span>}
        </label>
        )}
        {!owner && (
          <FormField label="Fanpage" name="fanpageUrl" type="url" placeholder="https://facebook.com/…" defaultValue={venue?.fanpageUrl ?? ""} disabled={pending || merged} error={fieldErrors.fanpageUrl} />
        )}
        <div className="grid grid-cols-2 gap-3">
          <label className="flex flex-col gap-1.5 text-sm">
            <span className="font-medium">Đặt tối thiểu</span>
            <select name="minBookingMinutes" defaultValue={String(venue?.minBookingMinutes ?? 60)} disabled={pending || merged} className={selectClass}>
              {[30, 60, 90, 120, 180].map((m) => (
                <option key={m} value={m}>
                  {m} phút
                </option>
              ))}
            </select>
          </label>
          {venue && !owner && (
            <label className="flex flex-col gap-1.5 text-sm">
              <span className="font-medium">Trạng thái</span>
              <select name="status" defaultValue={merged ? "ACTIVE" : venue.status} disabled={pending || merged} className={selectClass}>
                {(["ACTIVE", "HIDDEN", "CLOSED"] as const).map((s) => (
                  <option key={s} value={s}>
                    {STATUS_LABEL[s]}
                  </option>
                ))}
              </select>
            </label>
          )}
        </div>
        <div className="flex flex-wrap items-center gap-3">
          <SubmitButton pending={pending}>{venue ? "Lưu thay đổi" : "Thêm quán"}</SubmitButton>
          {!owner && (
            <Link href="/admin/venues" className="text-sm text-zinc-500 hover:underline">
              Hủy
            </Link>
          )}
          {venue && !merged && !owner && (
            <JobTrigger
              path={`/admin/venues/${venue.id}/geocode`}
              label="Chuẩn hóa địa chỉ"
              done="Đang tìm tọa độ (lưu địa chỉ trước khi bấm)."
            />
          )}
          {venue && (
            <Link href={`/venues/${venue.slug}`} className="ml-auto text-sm underline" target="_blank">
              Xem trang quán
            </Link>
          )}
        </div>
      </div>

      <div className="flex flex-col gap-3">
        <div className="grid grid-cols-2 gap-3">
          <FormField label="Vĩ độ" name="lat" inputMode="decimal" value={lat} onChange={(e) => setLat(e.target.value)} placeholder="21.0285" disabled={pending || merged} error={fieldErrors.lat} />
          <FormField label="Kinh độ" name="lng" inputMode="decimal" value={lng} onChange={(e) => setLng(e.target.value)} placeholder="105.8542" disabled={pending || merged} />
        </div>
        <p className={`text-xs ${outside ? "text-red-600" : "text-zinc-500"}`}>
          {outside
            ? "Tọa độ nằm ngoài Hà Nội, kiểm tra lại thứ tự vĩ độ, kinh độ."
            : "Bấm lên bản đồ để ghim vị trí quán, hoặc dán tọa độ từ Google Maps."}
          {(lat || lng) && !merged && (
            <button
              type="button"
              onClick={() => {
                setLat("");
                setLng("");
              }}
              className="ml-2 underline"
            >
              Xóa tọa độ
            </button>
          )}
        </p>
        <div className="h-96 overflow-hidden rounded-xl border border-zinc-200 dark:border-zinc-800">
          <LazyPinMap
            lat={outside ? null : latNum}
            lng={outside ? null : lngNum}
            onPick={(a, b) => {
              if (merged || pending) return;
              setLat(String(a));
              setLng(String(b));
            }}
          />
        </div>
      </div>
    </form>
  );
}

function parseCoord(v: string): number | null {
  const n = Number(v.trim().replace(",", "."));
  return v.trim() === "" || Number.isNaN(n) ? null : n;
}
