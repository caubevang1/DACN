/** Owner portal, claims, removal requests, notifications (backend: owner, notification). */

import type { PriceDraft, SourceBrief } from "@/lib/types/pipeline";

export type OwnedVenue = { id: number; name: string; slug: string; status: string; awaiting: number };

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
  requesterIsOwner: boolean;
  scope: RemovalScope | null;
  message: string | null;
  hasEvidence: boolean;
  status: RequestStatus;
  reviewNote: string | null;
  reviewerEmail: string | null;
  createdAt: string;
  reviewedAt: string | null;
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
  openingHours: HourView[];
  roomTypes: RoomTypeView[];
  rooms: RoomView[];
  priceList: PriceDraft | null;
  priceOrigin: string | null;
  priceConfirmedAt: string | null;
  awaitingConfirmation: number;
};

export type AwaitingRow = {
  id: number;
  type: "PRICE_LIST" | "EVENT";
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
