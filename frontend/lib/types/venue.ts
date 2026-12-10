/** Venue search API types (backend: vn.musicbox.venue.dto.VenueDtos). Prices in VND per hour. */

export type ChainRef = { slug: string; name: string };

/** Chain on the venue page, with its number of active venues. */
export type ChainInfo = ChainRef & { activeVenues: number };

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
  /** Any current event, closures and hour changes included */
  hasActiveEvent: boolean;
  /** A current promotion (the "deal" badge and map dot) */
  hasPromotion: boolean;
  /** Claimed by a verified owner */
  hasOwner: boolean;
  /** Uploaded or fanpage picture; null = monogram */
  avatarUrl: string | null;
  /** when open: end of the current range ("HH:mm:ss"); null when closed or open 24 hours */
  closesAt: string | null;
  /** when closed: next opening within a week (local "YYYY-MM-DDTHH:mm:ss"); null when open or without hours */
  opensAt: string | null;
};

export type VenuePage = { items: VenueSummary[]; total: number; page: number; size: number };

export type WardCount = { ward: string; venues: number };

/** weekday: 1 = Monday ... 7 = Sunday; times "HH:mm:ss" */
export type OpeningHour = { weekday: number; open: string; close: string; overnight: boolean };

/** rooms: active rooms of this type (0 when the venue has not listed its rooms). */
export type RoomType = { id: number; name: string; minCapacity: number; maxCapacity: number; rooms: number };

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
  chain: ChainInfo | null;
  fanpageUrl: string | null;
  minBookingMinutes: number;
  openNow: boolean;
  openingHours: OpeningHour[];
  roomTypes: RoomType[];
  priceList: PriceList | null;
  events: VenueEvent[];
  /** Claimed by a verified owner */
  hasOwner: boolean;
  /** Has an owner who takes online bookings (the owner may switch it off) */
  onlineBooking: boolean;
  /** Uploaded or fanpage picture; null = monogram */
  avatarUrl: string | null;
};

export type MergedVenue = { status: "MERGED"; redirectTo: string };

export type ChainDetail = {
  slug: string;
  name: string;
  venues: VenueSummary[];
  closedVenues: number;
  /** the page most of its venues share; null when each has its own */
  fanpageUrl: string | null;
  /** latest closing time in the week ("03:00"), "24/24" when a venue never closes */
  latestClose: string | null;
};
