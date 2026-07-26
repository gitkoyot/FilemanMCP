package com.example.filemanmcp.log;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * These rules decide what counts as "the same event", so the whole value of
 * {@code summarize_logs} rests on them. Over-normalising merges distinct problems into one
 * line; under-normalising produces one pattern per log line and says nothing.
 */
class LineNormalizerTest {

    @Test
    void collapsesLeadingLogbackTimestamp() {
        assertThat(LineNormalizer.normalize("2026-07-26 09:14:02,113 ERROR boom"))
                .isEqualTo("<TS> ERROR boom");
    }

    @Test
    void collapsesLeadingIsoTimestamp() {
        assertThat(LineNormalizer.normalize("2026-07-26T09:14:02.113Z ERROR boom")).isEqualTo("<TS> ERROR boom");
        assertThat(LineNormalizer.normalize("2026-07-26T09:14:02+02:00 ERROR boom")).isEqualTo("<TS> ERROR boom");
    }

    @Test
    void collapsesLeadingSyslogAndBareClockTimestamps() {
        assertThat(LineNormalizer.normalize("Jul 26 09:14:02 host sshd: boom")).isEqualTo("<TS> host sshd: boom");
        assertThat(LineNormalizer.normalize("09:14:02.113 boom")).isEqualTo("<TS> boom");
    }

    @Test
    void collapsesBracketedTimestamp() {
        assertThat(LineNormalizer.normalize("[2026-07-26 09:14:02] boom")).isEqualTo("<TS>] boom");
    }

    @Test
    void collapsesUuidsIpsHexAndNumbers() {
        assertThat(LineNormalizer.normalize("user 3f2504e0-4f89-11d3-9a0c-0305e82c3301 failed"))
                .isEqualTo("user <UUID> failed");
        assertThat(LineNormalizer.normalize("from 10.0.12.7 refused")).isEqualTo("from <IP> refused");
        assertThat(LineNormalizer.normalize("at 0xdeadbeef in frame")).isEqualTo("at <HEX> in frame");
        assertThat(LineNormalizer.normalize("retry 17 of 20")).isEqualTo("retry <N> of <N>");
    }

    @Test
    void leavesOrdinaryWordsAlone() {
        assertThat(LineNormalizer.normalize("connection reset by peer")).isEqualTo("connection reset by peer");
    }

    @Test
    void collapsesWhitespaceRuns() {
        assertThat(LineNormalizer.normalize("  boom   happened \t here ")).isEqualTo("boom happened here");
    }

    @Test
    void twoLinesOfTheSameEventShareAKey() {
        String first = LineNormalizer.normalize("2026-07-26 09:14:02,113 ERROR order 4711 failed after 350ms");
        String second = LineNormalizer.normalize("2026-07-26 09:15:44,001 ERROR order 4712 failed after 8ms");

        assertThat(first).isEqualTo(second).isEqualTo("<TS> ERROR order <N> failed after <N>ms");
    }

    @Test
    void twoDifferentEventsDoNotShareAKey() {
        assertThat(LineNormalizer.normalize("2026-07-26 09:14:02,113 ERROR disk full"))
                .isNotEqualTo(LineNormalizer.normalize("2026-07-26 09:14:02,113 ERROR timeout"));
    }

    @Test
    void reportsTheLeadingTimestampVerbatimOrNull() {
        assertThat(LineNormalizer.timestamp("2026-07-26 09:14:02,113 ERROR boom")).isEqualTo("2026-07-26 09:14:02,113");
        assertThat(LineNormalizer.timestamp("ERROR boom with no timestamp")).isNull();
    }

}
