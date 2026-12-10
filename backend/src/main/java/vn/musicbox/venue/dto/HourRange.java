package vn.musicbox.venue.dto;

/**
 * One opening range as the editors use it: weekday 1 = Monday ... 7 = Sunday, times HH:mm. The range belongs to its
 * start day; close <= open runs past midnight, 00:00 - 00:00 means 24 hours.
 */
public record HourRange(int weekday, String open, String close) {
}
