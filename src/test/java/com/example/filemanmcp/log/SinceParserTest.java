package com.example.filemanmcp.log;

import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * The shorthand forms matter most here: they are what a model will actually send, and
 * getting them wrong silently changes which files a search reads.
 */
class SinceParserTest {

    private static final Instant NOW = Instant.parse("2026-07-26T12:00:00Z");

    @Test
    void blankMeansNoLowerBound() {
        assertThat(SinceParser.parse(null, NOW)).isNull();
        assertThat(SinceParser.parse("   ", NOW)).isNull();
    }

    @Test
    void parsesShorthandUnits() {
        assertThat(SinceParser.parse("90s", NOW)).isEqualTo(NOW.minus(Duration.ofSeconds(90)));
        assertThat(SinceParser.parse("15m", NOW)).isEqualTo(NOW.minus(Duration.ofMinutes(15)));
        assertThat(SinceParser.parse("2h", NOW)).isEqualTo(NOW.minus(Duration.ofHours(2)));
        assertThat(SinceParser.parse("3d", NOW)).isEqualTo(NOW.minus(Duration.ofDays(3)));
    }

    @Test
    void shorthandIgnoresCaseAndSurroundingSpace() {
        assertThat(SinceParser.parse("  2H ", NOW)).isEqualTo(NOW.minus(Duration.ofHours(2)));
    }

    @Test
    void parsesIsoDuration() {
        assertThat(SinceParser.parse("PT15M", NOW)).isEqualTo(NOW.minus(Duration.ofMinutes(15)));
        assertThat(SinceParser.parse("P1D", NOW)).isEqualTo(NOW.minus(Duration.ofDays(1)));
    }

    @Test
    void parsesAbsoluteInstant() {
        assertThat(SinceParser.parse("2026-07-26T09:00:00Z", NOW)).isEqualTo(Instant.parse("2026-07-26T09:00:00Z"));
    }

    @Test
    void parsesAbsoluteTimeWithOffset() {
        assertThat(SinceParser.parse("2026-07-26T11:00:00+02:00", NOW))
                .isEqualTo(Instant.parse("2026-07-26T09:00:00Z"));
    }

    @Test
    void rejectsAnythingElseWithAnActionableMessage() {
        assertThatThrownBy(() -> SinceParser.parse("yesterday", NOW)).isInstanceOf(LogAccessException.class)
                .hasMessageContaining("cannot understand the time")
                .hasMessageContaining("15m");
        assertThatThrownBy(() -> SinceParser.parse("15 fortnights", NOW)).isInstanceOf(LogAccessException.class);
        assertThatThrownBy(() -> SinceParser.parse("-5m", NOW)).isInstanceOf(LogAccessException.class);
    }

}
