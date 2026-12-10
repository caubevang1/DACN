/** GET /api/search/parse: filters understood from a sentence, as /api/venues query parameters. */
export type SearchFilters = {
  q: string | null;
  ward: string | null;
  people: number | null;
  minPrice: number | null;
  maxPrice: number | null;
  date: string | null;
  from: string | null;
  to: string | null;
  openNow: boolean | null;
  nearMe: boolean | null;
  sort: string | null;
};

export type SearchChip = { label: string; keys: string[] };

export type ParseResult = {
  filters: SearchFilters;
  understood: SearchChip[];
  method: "RULES" | "AI" | "KEYWORD";
  /** rules-only reading (ai=false) with words left over that the AI may still understand */
  partial: boolean;
};

/** A sentence search shown above the results ("Đã hiểu: ..."). */
export type SearchIntent = { text: string; result: ParseResult };
