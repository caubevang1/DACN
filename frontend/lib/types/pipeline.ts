/** Pipeline types: sources, proposals, jobs (backend: ingestion, review, job). */

import { formatDate as formatVenueDate, TIME_ZONE } from "@/lib/venue/format";

export type SourceRow = {
  id: number;
  venueId: number | null;
  venueName: string | null;
  venueSlug: string | null;
  kind: "IMAGE" | "POST" | string;
  channel: string;
  url: string | null;
  hasFile: boolean;
  /** images of the source (owner posts may carry up to 5) */
  fileCount: number;
  preview: string | null;
  postedAt: string | null;
  collectedAt: string;
  result: "CHANGED" | "NO_NEW_INFO" | "IRRELEVANT" | null;
  jobId: number | null;
  jobStatus: JobStatus | null;
  jobAttempts: number | null;
  jobError: string | null;
  proposals: number;
  pendingProposals: number;
  firstPendingProposalId: number | null;
};

export type ProposalType = "PRICE_LIST" | "EVENT" | "OPENING_HOURS" | "ADDRESS" | "MERGE";
export type ProposalStatus = "PENDING" | "AWAITING_OWNER" | "APPROVED" | "REJECTED";

export type ProposalRow = {
  id: number;
  type: ProposalType;
  status: ProposalStatus;
  confidence: number | null;
  venueId: number;
  venueName: string;
  venueSlug: string;
  sourceId: number | null;
  sourceKind: string | null;
  model: string;
  summary: string | null;
  warnings: number;
  createdAt: string;
  reviewedAt: string | null;
};

export type ProposalPage = {
  items: ProposalRow[];
  total: number;
  page: number;
  size: number;
  pending: Partial<Record<ProposalType, number>>;
};

/** What "approve all" would do now; `lowConfidence` counts the approvable ones below `threshold` (0–1). */
export type ApproveAllPreview = { approvable: number; lowConfidence: number; heldBack: number; threshold: number; items: { id: number; fingerprint: string }[]; more: boolean };

export type VenueBrief = {
  id: number;
  slug: string;
  name: string;
  address: string | null;
  ward: string | null;
  lat: number | null;
  lng: number | null;
  phone: string | null;
  status: string;
  dataVersion: number;
  fanpageUrl: string | null;
  ownerEmail: string | null;
};

export type SourceBrief = {
  id: number;
  kind: string;
  channel: string;
  url: string | null;
  contentText: string | null;
  postedAt: string | null;
  collectedAt: string;
  hasFile: boolean;
  officialFanpage: boolean;
};

export type RoomTypeDraft = { name: string; minCapacity: number | null; maxCapacity: number | null };
export type RuleDraft = {
  roomType: string;
  days: number[];
  start: string;
  end: string;
  pricePerHour: number | null;
  unitGuessed: boolean;
};
export type PriceDraft = {
  effectiveFrom: string | null;
  roomTypes: RoomTypeDraft[];
  rules: RuleDraft[];
  notes: string | null;
  warnings?: string[];
};

export type EventDraft = {
  type: string;
  title: string;
  conditions: string | null;
  startDate: string;
  endDate: string;
  endGuessed: boolean;
  category?: string | null;
  reason?: string | null;
};

export type AddressDraft = {
  address: string;
  lat: number;
  lng: number;
  ward: string | null;
  wardMatched: boolean;
  approximate: boolean;
  movedMeters: number;
  displayName: string | null;
  previousAddress: string | null;
};

export type MergeDraft = {
  keepId: number;
  keepSlug: string;
  keepName: string;
  mergeId: number;
  mergeSlug: string;
  mergeName: string;
  distanceMeters: number | null;
  nameSimilarity: number;
  samePhone: boolean;
  reason: string | null;
};

export type CurrentEvent = {
  id: number;
  type: string;
  title: string;
  conditions: string | null;
  startDate: string;
  endDate: string;
  endGuessed: boolean;
  sourceUrl: string | null;
};

export type ProposalDetail = {
  id: number;
  type: ProposalType;
  status: ProposalStatus;
  confidence: number | null;
  model: string;
  promptVersion: string;
  /** Worker job that produced the proposal; null when made by hand */
  jobId: number | null;
  baseVersion: number | null;
  createdAt: string;
  reviewNote: string | null;
  reviewerEmail: string | null;
  reviewedAt: string | null;
  venue: VenueBrief;
  source: SourceBrief | null;
  content: unknown;
  current: unknown;
  problems: string[];
  guard: string | null;
  stale: boolean;
};

export type JobStatus = "PENDING" | "RUNNING" | "DONE" | "FAILED";

export type JobView = {
  id: number;
  type: string;
  payload: Record<string, unknown>;
  status: JobStatus;
  attempts: number;
  runAt: string;
  lockedUntil: string | null;
  lastError: string | null;
  createdAt: string;
  venueName: string | null;
};

export type JobPage = { items: JobView[]; counts: { pending: number; running: number; failed: number; done: number; doneLast24h: number } };

export const PROPOSAL_TYPE_LABEL: Record<ProposalType, string> = {
  PRICE_LIST: "Bảng giá",
  EVENT: "Sự kiện",
  OPENING_HOURS: "Giờ mở cửa",
  ADDRESS: "Địa chỉ",
  MERGE: "Gộp quán",
};

export const EVENT_TYPE_LABEL: Record<string, string> = {
  PROMOTION: "Khuyến mãi",
  TEMP_CLOSED: "Tạm đóng cửa",
  HOURS_CHANGE: "Đổi giờ mở cửa",
  OPENING: "Khai trương",
  OTHER: "Khác",
};

export const JOB_TYPE_LABEL: Record<string, string> = {
  extract_price: "Đọc ảnh bảng giá",
  read_post: "Đọc bài đăng",
  geocode_venue: "Chuẩn hóa địa chỉ",
  scan_duplicates: "Quét quán trùng",
  owner_follow_up: "Nhắc chủ quán, chuyển đề xuất quá hạn",
  crawl: "Thu thập fanpage",
  page_avatar: "Lấy ảnh đại diện fanpage",
};

/** GET /api/admin/venue-pages. */
export type VenuePageRow = {
  id: number;
  venueId: number;
  venueName: string;
  venueSlug: string;
  venueStatus: string;
  pageUrl: string;
  connected: boolean;
  lastPostAt: string | null;
  /** Start of the newest collected post */
  latestPostText: string | null;
  posts30d: number;
  lastJobId: number | null;
  lastJobStatus: JobStatus | null;
  lastJobError: string | null;
  lastJobAt: string | null;
  /** Uploaded or fanpage picture shown for the venue; null = none yet */
  avatarUrl: string | null;
};

export const JOB_STATUS_LABEL: Record<JobStatus, string> = {
  PENDING: "Đang chờ",
  RUNNING: "Đang chạy",
  DONE: "Xong",
  FAILED: "Lỗi",
};

/** Where a source came from (sources.channel). */
export const CHANNEL_LABEL: Record<string, string> = {
  APIFY: "fanpage",
  GRAPH_API: "fanpage",
  OWNER_SUBMIT: "chủ quán gửi",
  ADMIN_UPLOAD: "quản trị viên",
};

export const SOURCE_RESULT_LABEL: Record<string, string> = {
  CHANGED: "Có thông tin mới",
  NO_NEW_INFO: "Không có gì mới",
  IRRELEVANT: "Không liên quan",
};

/** "2026-12-05T21:00:00+07:00" -> "05/12/2026 21:00" in Hanoi time. */
export function formatDateTime(iso: string | null): string {
  if (!iso) return "—";
  return new Date(iso).toLocaleString("vi-VN", {
    timeZone: TIME_ZONE,
    day: "2-digit",
    month: "2-digit",
    year: "numeric",
    hour: "2-digit",
    minute: "2-digit",
  });
}

/** HH:mm in Hanoi time. */
export function formatTime(iso: string): string {
  return new Date(iso).toLocaleTimeString("vi-VN", { timeZone: TIME_ZONE, hour: "2-digit", minute: "2-digit" });
}

export function formatDate(iso: string | null): string {
  return iso ? formatVenueDate(iso) : "—";
}
