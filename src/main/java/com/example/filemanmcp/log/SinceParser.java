package com.example.filemanmcp.log;

import lombok.experimental.UtilityClass;

import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.format.DateTimeParseException;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Turns a caller's idea of "recently" into an instant.
 *
 * <p>
 * Three spellings are accepted, in this order:
 * <ol>
 * <li><b>shorthand</b> — {@code 30s}, {@code 15m}, {@code 2h}, {@code 3d}. This is the form
 * a model reaches for unprompted, and the reason this class exists: asking an LLM to
 * subtract fifteen minutes from the current time and format the result as ISO-8601 is a
 * reliable way to get a wrong answer;</li>
 * <li><b>ISO-8601 duration</b> — {@code PT15M}, {@code P1D};</li>
 * <li><b>absolute instant</b> — {@code 2026-07-26T09:00:00Z}, or with an offset such as
 * {@code 2026-07-26T11:00:00+02:00}.</li>
 * </ol>
 * The first two are relative to now and mean "no older than this".
 */
@UtilityClass
class SinceParser {

    private static final Pattern SHORTHAND = Pattern.compile("^(\\d+)\\s*([smhd])$", Pattern.CASE_INSENSITIVE);

    /**
     * @param value the caller's expression, or null/blank for "no lower bound"
     * @param now   the reference point for relative expressions
     * @return the earliest acceptable instant, or null when there is no bound
     * @throws LogAccessException when the expression is not one of the accepted forms
     */
    static Instant parse(String value, Instant now) {
        if (value == null || value.isBlank()) {
            return null;
        }
        String trimmed = value.trim();

        Matcher shorthand = SHORTHAND.matcher(trimmed);
        if (shorthand.matches()) {
            long amount = Long.parseLong(shorthand.group(1));
            return now.minus(switch (shorthand.group(2).toLowerCase(Locale.ROOT)) {
                case "s" -> Duration.ofSeconds(amount);
                case "m" -> Duration.ofMinutes(amount);
                case "h" -> Duration.ofHours(amount);
                default -> Duration.ofDays(amount);
            });
        }

        try {
            return now.minus(Duration.parse(trimmed));
        } catch (DateTimeParseException ignored) {
            // Not a duration; fall through to the absolute forms.
        }
        try {
            return Instant.parse(trimmed);
        } catch (DateTimeParseException ignored) {
            // Not a UTC instant either; try an offset date-time before giving up.
        }
        try {
            return OffsetDateTime.parse(trimmed).toInstant();
        } catch (DateTimeParseException ex) {
            throw new LogAccessException("cannot understand the time '" + value
                    + "'; use a shorthand like 15m, 2h or 3d, an ISO-8601 duration like PT15M, "
                    + "or an absolute instant like 2026-07-26T09:00:00Z");
        }
    }

}
