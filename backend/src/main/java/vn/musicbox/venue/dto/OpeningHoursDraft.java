package vn.musicbox.venue.dto;

import java.time.LocalDate;
import java.util.List;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

/** Content of an OPENING_HOURS proposal: the whole new week (a weekday without a range is closed). */
@JsonIgnoreProperties(ignoreUnknown = true)
public record OpeningHoursDraft(List<HourRange> hours, LocalDate effectiveFrom, String reason) {
}
