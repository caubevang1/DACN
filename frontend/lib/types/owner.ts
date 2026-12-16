/** Owner portal, claims, removal requests, notifications (backend: owner, notification). */

import type { PriceDraft, SourceBrief } from "@/lib/types/pipeline";

/** awaiting: changes from the owner's posts to confirm; todayBookings / pendingBookings: bookings starting today / waiting for the venue. */
export type OwnedVenue = {
  id: number;
  name: string;
  slug: string;
  status: string;
  address: string | null;
  awaiting: number;
  todayBookings: number;
  pendingBookings: number;
  activeRooms: number;
  totalRooms: number;
  avatarUrl: string | null;
};

export type RequestStatus = "PENDING" | "APPROVED" | "REJECTED" | "DONE";
export type RemovalScope = "VENUE" | "PRICE_LIST" | "EVENTS" | "OTHER";

export type MyRequest = {
  id: number;
  venueId: number;
  venueName: string;
  venueSlug: string;
  scope: RemovalScope | null;
  status: RequestStatus;
  reviewNote: string | null;
  createdAt: string;
  reviewedAt: string | null;
};

export type RequestRow = {
  id: number;
  venueId: number;
  venueName: string;
  venueSlug: string;
  venueStatus: string;
  currentOwnerEmail: string | null;
  userId: number;
  userEmail: string;
  userName: string;
  userPhone: string | null;
  /** Venues the requester already owns */
  userVenues: number;
  requesterIsOwner: boolean;
  scope: RemovalScope | null;
  message: string | null;
  /** claims only: why the requester manages the venue */
  role: ClaimRole | null;
  /** files attached, 0 to 5 */
  evidenceCount: number;
  status: RequestStatus;
  reviewNote: string | null;
  reviewerEmail: string | null;
  createdAt: string;
  reviewedAt: string | null;
};

export type ClaimRole = "OWNER" | "MANAGER" | "FANPAGE" | "OTHER";

export const CLAIM_ROLE_LABEL: Record<ClaimRole, string> = {
  OWNER: "Chủ quán",
  MANAGER: "Quản lý",
  FANPAGE: "Quản trị fanpage",
  OTHER: "Lý do khác",
};

export type RequestPage = { items: RequestRow[]; pending: number };

export type HourView = { weekday: number; open: string; close: string };
export type RoomTypeView = { id: number; name: string; minCapacity: number; maxCapacity: number; inUse: boolean };
export type RoomView = { id: number; name: string; roomType: string; active: boolean; hasBookings: boolean };

export type OwnerVenueData = {
  id: number;
  slug: string;
  name: string;
  dataVersion: number;
  /** the owner's switch: the "Đặt phòng" button shows on the venue page */
  onlineBooking: boolean;
  openingHours: HourView[];
  roomTypes: RoomTypeView[];
  rooms: RoomView[];
  priceList: PriceDraft | null;
  priceOrigin: string | null;
  priceConfirmedAt: string | null;
  scheduledPriceDates: string[];
  awaitingConfirmation: number;
};

export type AwaitingRow = {
  id: number;
  type: "PRICE_LIST" | "EVENT" | "OPENING_HOURS";
  summary: string | null;
  sourceId: number | null;
  createdAt: string;
  escalatesAt: string;
};

export type LineKind = "ADDED" | "CHANGED" | "REMOVED" | "ROOM_TYPE_ADDED" | "ROOM_TYPE_CHANGED";

export type DiffLine = {
  key: string;
  kind: LineKind;
  roomType: string;
  days: number[] | null;
  start: string | null;
  end: string | null;
  oldPrice: number | null;
  newPrice: number | null;
  oldMin: number | null;
  oldMax: number | null;
  newMin: number | null;
  newMax: number | null;
};

export type Decision = {
  key: string;
  action: "ACCEPT" | "DROP";
  pricePerHour?: number | null;
  minCapacity?: number | null;
  maxCapacity?: number | null;
};

export type ConfirmDetail = {
  id: number;
  type: "PRICE_LIST" | "EVENT" | string;
  status: string;
  venueId: number;
  venueName: string;
  venueVersion: number;
  stale: boolean;
  createdAt: string;
  escalatesAt: string;
  source: SourceBrief | null;
  lines: DiffLine[];
  currentPrice: PriceDraft | null;
  proposedPrice: PriceDraft | null;
  event: Record<string, unknown> | null;
  /** opening hours proposals: the week now and the week read from the post */
  currentHours: HourView[] | null;
  proposedHours: HourView[] | null;
  problems: string[];
};

export type NotificationView = {
  id: number;
  type: string;
  content: string;
  link: string | null;
  createdAt: string;
  readAt: string | null;
};

export type NotificationPage = { items: NotificationView[]; unread: number };

export const REQUEST_STATUS_LABEL: Record<RequestStatus, string> = {
  PENDING: "Chờ duyệt",
  APPROVED: "Đã duyệt",
  REJECTED: "Từ chối",
  DONE: "Đã xử lý",
};

export const REMOVAL_SCOPE_LABEL: Record<RemovalScope, string> = {
  VENUE: "Gỡ quán khỏi hệ thống",
  PRICE_LIST: "Gỡ bảng giá",
  EVENTS: "Gỡ các sự kiện đang hiển thị",
  OTHER: "Thông tin khác",
};

export const WEEKDAY_SHORT = ["T2", "T3", "T4", "T5", "T6", "T7", "CN"];
