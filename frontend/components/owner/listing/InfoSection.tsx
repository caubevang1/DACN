"use client";

import { X } from "lucide-react";
import { AvatarField } from "@/components/common/AvatarField";
import { Field, FormField } from "@/components/common/Field";
import { LazyPinMap } from "@/components/map/lazy";
import { Button } from "@/components/ui/button";
import { Select, SelectContent, SelectItem, SelectTrigger, SelectValue } from "@/components/ui/select";
import { HANOI_BOUNDS, type VenueEditView, type VenueFormBody } from "@/lib/types/admin";

/** Editable venue info, all as text so half-typed values stay as typed. */
export type InfoValue = { name: string; address: string; ward: string; phone: string; minBooking: string; lat: string; lng: string };

/** Backend cross-field errors that belong to one field. */
const FIELD_ALIAS: Record<string, string> = {
  coordinatesPaired: "lat",
  coordinatesInHanoi: "lat",
  phoneValid: "phone",
  minBookingStep: "minBookingMinutes",
};

export function infoValue(v: VenueEditView): InfoValue {
  return {
    name: v.name,
    address: v.address ?? "",
    ward: v.ward ?? "",
    phone: v.phone ?? "",
    minBooking: String(v.minBookingMinutes),
    lat: v.lat != null ? String(v.lat) : "",
    lng: v.lng != null ? String(v.lng) : "",
  };
}

/** The part of the listing save the server reads; status, chain and fanpage stay as the admin set them. */
export function infoBody(v: InfoValue, venue: VenueEditView): VenueFormBody {
  const text = (s: string) => (s.trim() === "" ? null : s.trim());
  return {
    name: v.name.trim(),
    address: text(v.address),
    ward: text(v.ward),
    phone: text(v.phone),
    lat: parseCoord(v.lat),
    lng: parseCoord(v.lng),
    minBookingMinutes: Number(v.minBooking),
    chainSlug: venue.chainSlug,
    fanpageUrl: venue.fanpageUrl,
  };
}

/** Server field errors of the info part ("info.name", "info.coordinatesInHanoi"…) by field. */
export function infoErrors(fields: Record<string, string>): Record<string, string> {
  const out: Record<string, string> = {};
  for (const [k, v] of Object.entries(fields)) {
    if (!k.startsWith("info.")) continue;
    const key = k.slice(5);
    out[FIELD_ALIAS[key] ?? key] ??= v;
  }
  return out;
}

export const infoSummary = (v: InfoValue) => [v.address.trim() || "Chưa có địa chỉ", v.phone.trim()].filter(Boolean).join(" · ");

type Props = { venue: VenueEditView; value: InfoValue; onChange: (v: InfoValue) => void; disabled: boolean; errors: Record<string, string> };

/** Name, address, phone, minimum booking and the map pin; the avatar uploads at once. */
export function InfoSection({ venue, value, onChange, disabled, errors }: Props) {
  const set = (patch: Partial<InfoValue>) => onChange({ ...value, ...patch });
  const lat = parseCoord(value.lat);
  const lng = parseCoord(value.lng);
  const outside =
    lat != null && lng != null && (lat < HANOI_BOUNDS.latMin || lat > HANOI_BOUNDS.latMax || lng < HANOI_BOUNDS.lngMin || lng > HANOI_BOUNDS.lngMax);

  return (
    <div className="grid grid-cols-2 gap-4">
      <AvatarField path={`/owner/venues/${venue.id}/avatar`} name={venue.name} initial={venue.avatar} disabled={disabled} />
      <FormField
        label="Tên quán"
        name="name"
        className="col-span-2"
        value={value.name}
        onChange={(e) => set({ name: e.target.value })}
        required
        maxLength={200}
        disabled={disabled}
        error={errors.name}
      />
      <FormField
        label="Địa chỉ"
        name="address"
        className="col-span-2"
        value={value.address}
        onChange={(e) => set({ address: e.target.value })}
        maxLength={300}
        disabled={disabled}
        error={errors.address}
      />
      <FormField
        label="Phường"
        name="ward"
        className="col-span-2 sm:col-span-1"
        value={value.ward}
        onChange={(e) => set({ ward: e.target.value })}
        maxLength={100}
        disabled={disabled}
        error={errors.ward}
      />
      <FormField
        label="Số điện thoại"
        name="phone"
        type="tel"
        inputMode="tel"
        className="col-span-2 sm:col-span-1"
        value={value.phone}
        onChange={(e) => set({ phone: e.target.value })}
        disabled={disabled}
        error={errors.phone}
      />
      <Field label="Đặt tối thiểu" htmlFor="minBookingMinutes" error={errors.minBookingMinutes} className="col-span-2 sm:col-span-1">
        <Select value={value.minBooking} onValueChange={(minBooking) => set({ minBooking })} disabled={disabled}>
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
      <p className="col-span-2 text-sm text-text-secondary sm:col-span-1 sm:self-end sm:pb-2">
        Trạng thái, chuỗi và fanpage do quản trị viên quản lý.
      </p>

      <div className="col-span-2 flex flex-col gap-2">
        <span className="text-[13px] font-medium">Vị trí trên bản đồ</span>
        <div className="isolate h-[320px] overflow-hidden rounded-media border border-border-soft">
          <LazyPinMap
            lat={outside ? null : lat}
            lng={outside ? null : lng}
            onPick={(a, b) => {
              if (!disabled) set({ lat: String(a), lng: String(b) });
            }}
          />
        </div>
        <div className="grid grid-cols-[1fr_1fr_auto] items-start gap-3">
          <FormField
            label="Vĩ độ"
            name="lat"
            inputMode="decimal"
            className="[&_input]:tabular-nums"
            value={value.lat}
            onChange={(e) => set({ lat: e.target.value })}
            placeholder="21.0285"
            disabled={disabled}
            error={errors.lat}
          />
          <FormField
            label="Kinh độ"
            name="lng"
            inputMode="decimal"
            className="[&_input]:tabular-nums"
            value={value.lng}
            onChange={(e) => set({ lng: e.target.value })}
            placeholder="105.8542"
            disabled={disabled}
          />
          {value.lat || value.lng ? (
            <Button
              type="button"
              variant="ghost"
              size="icon-sm"
              className="mt-[30px]"
              aria-label="Xóa tọa độ"
              onClick={() => set({ lat: "", lng: "" })}
            >
              <X aria-hidden />
            </Button>
          ) : (
            <span />
          )}
        </div>
        <p className={`text-xs ${outside ? "text-destructive-foreground" : "text-text-secondary"}`}>
          {outside
            ? "Tọa độ nằm ngoài Hà Nội, kiểm tra lại thứ tự vĩ độ, kinh độ."
            : "Bấm lên bản đồ hoặc kéo ghim để chỉnh vị trí, hoặc dán tọa độ từ Google Maps."}
        </p>
      </div>
    </div>
  );
}

function parseCoord(v: string): number | null {
  const n = Number(v.trim().replace(",", "."));
  return v.trim() === "" || Number.isNaN(n) ? null : n;
}
