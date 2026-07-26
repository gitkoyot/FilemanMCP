package com.example.filemanmcp.log;

import com.example.filemanmcp.log.model.LogPattern;
import com.example.filemanmcp.log.model.LogSummary;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.io.BufferedReader;
import java.io.IOException;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * Counts how often each kind of line occurs, instead of returning the lines themselves.
 *
 * <p>
 * One streaming pass: normalise each line to a grouping key via {@link LineNormalizer}, count
 * the keys, then return the most frequent ones. Memory is bounded by the number of
 * <em>distinct</em> patterns rather than by the size of the logs, and even that is capped —
 * once {@code maxDistinctKeys} keys are known, new ones are no longer tracked and the result
 * says so. Counts for patterns already being tracked stay exact, which is the property worth
 * preserving: the answer to "what is flooding this log" cannot be a pattern the guard threw
 * away, because a flood is by definition seen early and often.
 *
 * <p>
 * There is no grep equivalent of this, so it always runs in Java.
 */
@Slf4j
@RequiredArgsConstructor
@Component
class LogLineSummarizer {

    private final LogPathResolver resolver;

    private static Pattern compileFilter(SummarySpec spec) {
        if (spec.filter() == null || spec.filter().isBlank()) {
            return null;
        }
        int flags = spec.ignoreCase() ? Pattern.CASE_INSENSITIVE : 0;
        return Pattern.compile(spec.regex() ? spec.filter() : Pattern.quote(spec.filter()), flags);
    }

    /**
     * @param files        existing, readable, size-checked files inside the log root
     * @param filesSkipped how many candidates were dropped before this point, for reporting
     * @param spec         validated and clamped parameters
     */
    LogSummary summarize(List<Path> files, int filesSkipped, SummarySpec spec) {
        Pattern filter = compileFilter(spec);
        Map<String, Accumulator> byPattern = new HashMap<>();
        long linesScanned = 0;
        long matchedLines = 0;
        boolean truncated = false;

        for (Path file : files) {
            String relative = this.resolver.relativize(file);
            try (BufferedReader reader = LogReaders.newReader(file)) {
                String line;
                long lineNumber = 0;
                while ((line = reader.readLine()) != null) {
                    lineNumber++;
                    linesScanned++;
                    if (filter != null && !filter.matcher(line).find()) {
                        continue;
                    }
                    matchedLines++;
                    String key = LineNormalizer.normalize(line);
                    Accumulator accumulator = byPattern.get(key);
                    if (accumulator == null) {
                        if (byPattern.size() >= spec.maxDistinctKeys()) {
                            // Counted in matchedLines but not grouped, so the totals stay
                            // honest even though this pattern will not be reported.
                            truncated = true;
                            continue;
                        }
                        accumulator = new Accumulator(key, LineNormalizer.example(line));
                        byPattern.put(key, accumulator);
                    }
                    accumulator.record(relative, lineNumber, LineNormalizer.timestamp(line));
                }
            } catch (IOException ex) {
                log.warn("skipping unreadable log file {}: {}", relative, ex.getMessage());
            }
        }

        List<LogPattern> patterns = byPattern.values()
                .stream()
                .sorted(Comparator.comparingLong(Accumulator::count).reversed())
                .limit(spec.maxPatterns())
                .map(Accumulator::toPattern)
                .toList();
        return new LogSummary(spec.filter(), spec.regex(), files.size(), filesSkipped, linesScanned, matchedLines,
                byPattern.size(), truncated, patterns);
    }

    /**
     * Running totals for one pattern. Deliberately mutable and package-private to the
     * enclosing class: it is written once per matching line, so allocating a new immutable
     * value each time would dominate the cost of the scan.
     */
    private static final class Accumulator {

        private final String pattern;

        private final String example;

        private long count;

        private String firstPath;

        private long firstLine;

        private String firstTimestamp;

        private String lastPath;

        private long lastLine;

        private String lastTimestamp;

        private Accumulator(String pattern, String example) {
            this.pattern = pattern;
            this.example = example;
        }

        private void record(String path, long lineNumber, String timestamp) {
            if (this.count == 0) {
                this.firstPath = path;
                this.firstLine = lineNumber;
                this.firstTimestamp = timestamp;
            }
            this.count++;
            this.lastPath = path;
            this.lastLine = lineNumber;
            this.lastTimestamp = timestamp;
        }

        private long count() {
            return this.count;
        }

        private LogPattern toPattern() {
            return new LogPattern(this.pattern, this.count, this.example, this.firstPath, this.firstLine,
                    this.firstTimestamp, this.lastPath, this.lastLine, this.lastTimestamp);
        }

    }

}
