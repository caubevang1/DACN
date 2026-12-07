/** Venue search API types (backend: vn.musicbox.venue.dto.VenueDtos). Prices in VND per hour. */

export type ChainRef = { slug: string; name: string };

export type VenueSummary = {
  id: number;
  slug: string;
  name: string;
  address: string | null;
  ward: string | null;
  lat: number | null;
  lng: number | null;
  distanceM: number | null;
  chain: ChainRef | null;
  priceFrom: number | null;
  priceTo: number | null;
  priceConfirmedAt: string | null;
  openNow: boolean;
  hasActiveEvent: boolean;
};

export type VenuePage = { items: VenueSummary[]; total: number; page: number; size: number };

export type WardCount = { ward: string; venues: number };

/** weekday: 1 = Monday ... 7 = Sunday; times "HH:mm:ss" */
export type OpeningHour = { weekday: number; open: string; close: string; overnight: boolean };

export type RoomType = { id: number; name: string; minCapacity: number; maxCapacity: number };

export type PriceRule = { days: number[]; start: string; end: string; pricePerHour: number; unitGuessed: boolean };

export type PriceGroup = {
  roomTypeId: number;
  roomType: string;
  minCapacity: number;
  maxCapacity: number;
  rules: PriceRule[];
};

export type PriceOrigin = "AI" | "OWNER" | "OWNER_CONFIRMED" | "ADMIN";

export type PriceList = {
  id: number;
  origin: PriceOrigin;
  effectiveFrom: string;
  confirmedAt: string;
  stale: boolean;
  /** channel APIFY / GRAPH_API = read from the fanpage, not confirmed by the venue. */
  source: { kind: string; channel: string; url: string | null; postedAt: string | null; collectedAt: string } | null;
  groups: PriceGroup[];
};

export type VenueEvent = {
  id: number;
  type: "PROMOTION" | "TEMP_CLOSED" | "HOURS_CHANGE" | "OPENING" | "OTHER";
  title: string;
  conditions: string | null;
  startDate: string;
  endDate: string;
  endGuessed: boolean;
  sourceUrl: string | null;
  sourceChannel: string | null;
};

export type VenueDetail = {
  id: number;
  slug: string;
  name: string;
  status: "ACTIVE" | "CLOSED";
  address: string | null;
  ward: string | null;
  lat: number | null;
  lng: number | null;
  phone: string | null;
  chain: ChainRef | null;
  fanpageUrl: string | null;
  minBookingMinutes: number;
  openNow: boolean;
  openingHours: OpeningHour[];
  roomTypes: RoomType[];
  priceList: PriceList | null;
  events: VenueEvent[];
  /** Claimed by a verified owner */
  hasOwner: boolean;
};

export type MergedVenue = { status: "MERGED"; redirectTo: string };

export type ChainDetail = { slug: string; name: string; venues: VenueSummary[] };
