/** Kiểu dữ liệu trang quản trị quán (backend: vn.musicbox.venue.dto.AdminVenueDtos). */

export type VenueStatus = "ACTIVE" | "HIDDEN" | "CLOSED" | "MERGED";

export type AdminVenueRow = {
  id: number;
  slug: string;
  name: string;
  ward: string | null;
  status: VenueStatus;
  chain: string | null;
  hasLocation: boolean;
  ownerEmail: string | null;
  dataVersion: number;
};

export type AdminVenuePage = { items: AdminVenueRow[]; total: number; page: number; size: number };

export type ChainOption = { slug: string; name: string };

export type VenueEditView = {
  id: number;
  slug: string;
  name: string;
  address: string | null;
  ward: string | null;
  lat: number | null;
  lng: number | null;
  phone: string | null;
  status: VenueStatus;
  chainSlug: string | null;
  fanpageUrl: string | null;
  minBookingMinutes: number;
  dataVersion: number;
  ownerEmail: string | null;
};

export type VenueFormBody = {
  name: string;
  address: string | null;
  ward: string | null;
  lat: number | null;
  lng: number | null;
  phone: string | null;
  status?: Exclude<VenueStatus, "MERGED">;
  chainSlug: string | null;
  fanpageUrl: string | null;
  minBookingMinutes: number;
  dataVersion?: number;
};

export type ImportReport = {
  dryRun: boolean;
  total: number;
  created: { line: number; name: string; slug: string; chain: string | null; newChain: boolean }[];
  skipped: { line: number; name: string; reason: string }[];
  errors: { line: number; message: string }[];
};

/** Khung tọa độ Hà Nội, khớp với kiểm tra ở backend. */
export const HANOI_BOUNDS = { latMin: 20.5, latMax: 21.4, lngMin: 105.2, lngMax: 106.1 };

export const STATUS_LABEL: Record<VenueStatus, string> = {
  ACTIVE: "Đang hiển thị",
  HIDDEN: "Ẩn",
  CLOSED: "Đã đóng cửa",
  MERGED: "Đã gộp",
};
