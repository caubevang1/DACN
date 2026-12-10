/** Venue admin types (backend: vn.musicbox.venue.dto.AdminVenueDtos). */

export type VenueStatus = "ACTIVE" | "HIDDEN" | "CLOSED" | "MERGED";

export type AdminVenueRow = {
  id: number;
  slug: string;
  name: string;
  address: string | null;
  ward: string | null;
  status: VenueStatus;
  chain: string | null;
  hasLocation: boolean;
  ownerEmail: string | null;
  ownerName: string | null;
  dataVersion: number;
  avatarUrl: string | null;
};

/** missingLocation: venues (not merged) without coordinates, regardless of the filters. */
export type AdminVenuePage = {
  items: AdminVenueRow[];
  total: number;
  page: number;
  size: number;
  missingLocation: number;
  /** counts over every venue that is not merged, regardless of the filters */
  stats: { all: number; active: number; missingLocation: number; withOwner: number };
};

/** GET /api/admin/summary: what waits for an admin (sidebar badges). */
export type AdminSummary = { proposals: number; claims: number; removals: number; failedJobs: number };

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
  avatar: AvatarView;
};

/** Venue avatar as shown: the uploaded picture wins over the fanpage one. */
export type AvatarView = { url: string | null; source: "UPLOAD" | "FANPAGE" | null };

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
  created: {
    line: number;
    name: string;
    slug: string;
    address: string | null;
    ward: string | null;
    chain: string | null;
    newChain: boolean;
    hasLocation: boolean;
  }[];
  skipped: { line: number; name: string; reason: string }[];
  /** rows left out, with what the file said so they can be found */
  errors: { line: number; name: string | null; address: string | null; ward: string | null; message: string }[];
};

/** Hanoi bounding box, same as the backend check. */
export const HANOI_BOUNDS = { latMin: 20.5, latMax: 21.4, lngMin: 105.2, lngMax: 106.1 };

export const STATUS_LABEL: Record<VenueStatus, string> = {
  ACTIVE: "Đang hiển thị",
  HIDDEN: "Ẩn",
  CLOSED: "Đã đóng cửa",
  MERGED: "Đã gộp",
};
