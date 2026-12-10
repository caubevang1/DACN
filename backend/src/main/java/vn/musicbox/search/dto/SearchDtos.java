package vn.musicbox.search.dto;

import java.time.LocalDate;
import java.util.List;

/** Sentence search: the filters understood from a sentence, as query parameters of GET /api/venues. */
public final class SearchDtos {

    private SearchDtos() {
    }

    /** Same names as {@code VenueSearchParams}; from/to are HH:mm. nearMe asks the browser for its position. */
    public record SearchFilters(String q, String ward, Integer people, Integer minPrice, Integer maxPrice,
            LocalDate date, String from, String to, Boolean openNow, Boolean nearMe, String sort) {

        public static final SearchFilters EMPTY = new SearchFilters(null, null, null, null, null, null, null, null,
                null, null, null);

        public SearchFilters withQ(String newQ) {
            return new SearchFilters(newQ, ward, people, minPrice, maxPrice, date, from, to, openNow, nearMe, sort);
        }
    }

    /**
     * method: RULES (rules understood all), AI (model helped), KEYWORD (name search or fallback).
     * partial: a rules-only reading with words left over, which a call with the model may still improve.
     */
    public record ParseResult(SearchFilters filters, List<Chip> understood, String method, boolean partial) {

        public ParseResult(SearchFilters filters, List<Chip> understood, String method) {
            this(filters, understood, method, false);
        }
    }

    /** One understood filter as shown to the user; keys = the query parameters removing it clears. */
    public record Chip(String label, List<String> keys) {
    }
}
