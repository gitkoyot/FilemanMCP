package com.example.filemanmcp.log;

import lombok.experimental.UtilityClass;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Reduces a log line to the shape it shares with every other occurrence of the same event.
 *
 * <p>
 * This is what makes summarising possible. Two lines like
 * <pre>
 * 2026-07-26 09:14:02,113 ERROR order 4711 failed for user 8f2a-... after 350ms
 * 2026-07-26 09:14:07,882 ERROR order 4712 failed for user b91c-... after 12ms
 * </pre>
 * are the same event, and grouping them requires throwing away exactly the parts that make
 * them look different: timestamps, identifiers, numbers. Both collapse to
 * {@code <TS> ERROR order <N> failed for user <UUID> after <N>ms} and can be counted.
 *
 * <p>
 * The substitutions are deliberately blunt. Over-normalising merges events that are
 * genuinely distinct; under-normalising produces one "pattern" per line and tells you
 * nothing. The current set errs towards merging, because a summary of ten groups is useful
 * and a summary of ten thousand is not — the raw lines are still one
 * {@code search_logs} call away when the grouping hides something.
 */
@UtilityClass
class LineNormalizer {

    /**
     * Longest key kept for grouping. Two lines identical for 300 characters are the same
     * event for practical purposes, and this bounds the memory a pathological log can cost.
     */
    private static final int MAX_KEY_LENGTH = 300;

    /**
     * Longest raw example line reported back to the caller.
     */
    private static final int MAX_EXAMPLE_LENGTH = 500;

    /**
     * A timestamp at the start of the line, in the formats that cover most of what real
     * loggers emit: ISO-8601, the {@code yyyy-MM-dd HH:mm:ss,SSS} that Logback and Log4j
     * default to, the syslog {@code MMM dd HH:mm:ss}, and a bare wall clock.
     *
     * <p>
     * Matched for display and for normalisation only. Nothing here parses it into an
     * instant, so no per-deployment format configuration is needed and no ordering decision
     * depends on getting it right.
     */
    private static final Pattern LEADING_TIMESTAMP = Pattern.compile("^[\\[\\s]*("
            + "\\d{4}-\\d{2}-\\d{2}[T ]\\d{2}:\\d{2}:\\d{2}(?:[.,]\\d{1,9})?(?:Z|[+-]\\d{2}:?\\d{2})?"
            + "|[A-Z][a-z]{2} {1,2}\\d{1,2} \\d{2}:\\d{2}:\\d{2}"
            + "|\\d{2}:\\d{2}:\\d{2}(?:[.,]\\d{1,3})?"
            + ")");

    private static final Pattern UUID = Pattern.compile(
            "\\b[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}\\b");

    private static final Pattern IPV4 = Pattern.compile("\\b\\d{1,3}(?:\\.\\d{1,3}){3}\\b");

    /**
     * Hex literals and long hex blobs — thread ids, hashes, object addresses. The lookahead
     * requires at least one digit so ordinary words made only of the letters a-f
     * ({@code deadbeef} aside) are left alone.
     */
    private static final Pattern HEX = Pattern.compile("\\b0[xX][0-9a-fA-F]+\\b|\\b(?=[0-9a-fA-F]*\\d)[0-9a-fA-F]{8,}\\b");

    private static final Pattern NUMBER = Pattern.compile("\\d+");

    private static final Pattern WHITESPACE_RUN = Pattern.compile("\\s+");

    /**
     * @return the leading timestamp exactly as written, or null when the line does not start
     * with one
     */
    static String timestamp(String line) {
        Matcher matcher = LEADING_TIMESTAMP.matcher(line);
        return matcher.find() ? matcher.group(1) : null;
    }

    /**
     * @return the grouping key for this line
     */
    static String normalize(String line) {
        Matcher timestamp = LEADING_TIMESTAMP.matcher(line);
        String result = timestamp.find() ? "<TS>" + line.substring(timestamp.end()) : line;
        result = UUID.matcher(result).replaceAll("<UUID>");
        result = IPV4.matcher(result).replaceAll("<IP>");
        result = HEX.matcher(result).replaceAll("<HEX>");
        result = NUMBER.matcher(result).replaceAll("<N>");
        result = WHITESPACE_RUN.matcher(result).replaceAll(" ").trim();
        return truncate(result, MAX_KEY_LENGTH);
    }

    /**
     * @return the raw line, shortened so one enormous line cannot dominate a response
     */
    static String example(String line) {
        return truncate(line.strip(), MAX_EXAMPLE_LENGTH);
    }

    private static String truncate(String value, int limit) {
        return (value.length() <= limit) ? value : value.substring(0, limit) + "...";
    }

}
