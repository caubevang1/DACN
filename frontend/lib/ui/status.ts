/**
 * Status -> badge mapping for every entity, one place for the whole app (design handoff §03).
 * Labels stay next to their types in lib/types; this file only decides how a status looks.
 */
import type { BadgeVariant } from "@/components/ui/badge";
import type { VenueStatus } from "@/lib/types/admin";
import { STATUS_LABEL } from "@/lib/types/admin";
import type { Booking, BookingStatus } from "@/lib/types/booking";
import { BOOKING_STATUS_LABEL } from "@/lib/types/booking";
import type { RequestStatus } from "@/lib/types/owner";
import { REQUEST_STATUS_LABEL } from "@/lib/types/owner";
import type { JobStatus, ProposalStatus, SourceRow } from "@/lib/types/pipeline";
import { EVENT_TYPE_LABEL, JOB_STATUS_LABEL } from "@/lib/types/pipeline";
import type { PriceOrigin, VenueEvent } from "@/lib/types/venue";
import { NO_HOURS_LABEL, PRICE_ORIGIN_LABEL, type OpenState } from "@/lib/venue/format";

export type StatusLook = { label: string; variant: BadgeVariant; dot: boolean };

const look = (label: string, variant: BadgeVariant, dot = true): StatusLook => ({ label, variant, dot });

/** Admin view of a venue record. */
export function venueRecordStatus(status: VenueStatus): StatusLook {
  const variant: Record<VenueStatus, BadgeVariant> = {
    ACTIVE: "success",
    HIDDEN: "neutral",
    CLOSED: "danger",
    MERGED: "outline",
  };
  return look(STATUS_LABEL[status], variant[status], status !== "MERGED");
}

/** Public view: open right now, closed for the night, hours not known, or gone for good. */
export function venueOpenStatus(state: OpenState | "GONE", long = false): StatusLook {
  switch (state) {
    case "GONE":
      return look("Đã ngừng hoạt động", "danger");
    case "OPEN":
      return look(long ? "Đang mở cửa" : "Đang mở", "success");
    case "CLOSED":
      return look(long ? "Đang đóng cửa" : "Đang đóng", "neutral");
    case "UNKNOWN":
      return look(NO_HOURS_LABEL, "outline", false);
  }
}

/** A booking as its customer sees it; an unconfirmed hold past its deadline reads as expired. */
export function bookingStatus(b: Pick<Booking, "status" | "expiresAt">, now = Date.now()): StatusLook {
  if (b.status === "PENDING" && b.expiresAt && new Date(b.expiresAt).getTime() <= now) {
    return look("Quá hạn xác nhận", "outline", false);
  }
  const variant: Record<BookingStatus, BadgeVariant> = {
    PENDING: "warning",
    CONFIRMED: "success",
    CANCELLED: "danger",
    COMPLETED: "neutral",
  };
  return look(BOOKING_STATUS_LABEL[b.status], variant[b.status]);
}

export const PROPOSAL_STATUS_LABEL: Record<ProposalStatus, string> = {
  PENDING: "Chờ duyệt",
  AWAITING_OWNER: "Chờ chủ quán",
  APPROVED: "Đã duyệt",
  REJECTED: "Đã từ chối",
};

export function proposalStatus(status: ProposalStatus): StatusLook {
  const variant: Record<ProposalStatus, BadgeVariant> = {
    PENDING: "warning",
    AWAITING_OWNER: "warning",
    APPROVED: "success",
    REJECTED: "danger",
  };
  return look(PROPOSAL_STATUS_LABEL[status], variant[status]);
}

export function jobStatus(status: JobStatus, attempts = 0): StatusLook {
  switch (status) {
    case "PENDING":
      return look(JOB_STATUS_LABEL.PENDING, "neutral");
    case "RUNNING":
      return look(JOB_STATUS_LABEL.RUNNING, "info", false);
    case "DONE":
      return look(JOB_STATUS_LABEL.DONE, "success");
    case "FAILED":
      return look(attempts > 1 ? `Lỗi · ${attempts} lần` : JOB_STATUS_LABEL.FAILED, "danger");
  }
}

export function requestStatus(status: RequestStatus): StatusLook {
  const variant: Record<RequestStatus, BadgeVariant> = {
    PENDING: "warning",
    APPROVED: "success",
    REJECTED: "danger",
    DONE: "neutral",
  };
  return look(REQUEST_STATUS_LABEL[status], variant[status]);
}

/** Confidence bar colour: ≥ 85 green, 60–84 amber, below 60 red. */
export function confidenceTone(confidence: number | null): "success" | "warning" | "danger" | "neutral" {
  if (confidence == null) return "neutral";
  const pct = confidence * 100;
  return pct >= 85 ? "success" : pct >= 60 ? "warning" : "danger";
}

/** Venue event type (a category, so no status dot). */
export function eventType(type: VenueEvent["type"]): StatusLook {
  const variant: Record<VenueEvent["type"], BadgeVariant> = {
    PROMOTION: "warning",
    TEMP_CLOSED: "danger",
    HOURS_CHANGE: "info",
    OPENING: "primary",
    OTHER: "neutral",
  };
  return look(EVENT_TYPE_LABEL[type] ?? type, variant[type] ?? "neutral", false);
}

/** Who stands behind a price list: the venue (green), an admin (blue) or the AI reading a post (outline). */
export function priceOrigin(origin: PriceOrigin): StatusLook {
  const variant: Record<PriceOrigin, BadgeVariant> = {
    OWNER: "success",
    OWNER_CONFIRMED: "success",
    ADMIN: "info",
    AI: "outline",
  };
  return look(PRICE_ORIGIN_LABEL[origin], variant[origin], false);
}

/** A venue as its owner sees it: live, hidden from search, or closed. */
export function ownerVenueStatus(status: string): StatusLook {
  if (status === "ACTIVE") return look("Đang hoạt động", "success");
  if (status === "HIDDEN") return look("Đang ẩn", "neutral", false);
  if (status === "CLOSED") return look("Đã đóng cửa", "danger");
  return look(status, "outline", false);
}

/** What became of a submitted post: still being read, failed, waiting for a decision, or settled. */
export function sourceOutcome(s: Pick<SourceRow, "jobStatus" | "result" | "pendingProposals">): StatusLook {
  if (s.jobStatus === "PENDING" || s.jobStatus === "RUNNING") return look("Đang xử lý", "info", false);
  if (s.jobStatus === "FAILED") return look("Lỗi", "danger");
  if (s.pendingProposals > 0) return look("Chờ xác nhận", "warning");
  if (s.result === "CHANGED") return look("Đã có thay đổi", "success");
  if (s.result === "NO_NEW_INFO") return look("Không có gì mới", "neutral");
  if (s.result === "IRRELEVANT") return look("Bỏ qua", "neutral");
  return look("Đã nhận", "outline", false);
}
