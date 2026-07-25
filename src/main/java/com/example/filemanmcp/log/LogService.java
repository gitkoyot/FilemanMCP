package com.example.filemanmcp.log;

import com.example.filemanmcp.config.LogsProperties;
import com.example.filemanmcp.log.model.LogContent;
import com.example.filemanmcp.log.model.LogFileInfo;
import com.example.filemanmcp.log.model.LogSearchMatch;
import com.example.filemanmcp.log.model.LogSearchResult;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.CharsetDecoder;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileSystems;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.PathMatcher;
import java.nio.file.attribute.BasicFileAttributes;
import java.time.Instant;
import java.util.*;
import java.util.regex.Pattern;
import java.util.regex.PatternSyntaxException;
import java.util.stream.Stream;

/**
 * Read-only access to the configured log directory.
 *
 * <p>
 * All four operations stream their input, so memory use is bounded by the requested
 * result size rather than by file size. Reading is deliberately forgiving about encoding:
 * log files routinely contain bytes that are not valid UTF-8, and a decoding error must
 * not fail an entire investigation, so malformed input is replaced rather than rejected.
 *
 * <p>
 * Every caller-supplied path goes through {@link LogPathResolver}; this class never
 * touches the file system with an unvalidated path.
 */
@Service
public class LogService {

    private static final Logger logger = LoggerFactory.getLogger(LogService.class);

    private final LogPathResolver resolver;

    private final LogsProperties properties;

    private final List<PathMatcher> includeMatchers;

    public LogService(LogPathResolver resolver, LogsProperties properties) {
        this.resolver = resolver;
        this.properties = properties;
        this.includeMatchers = properties.getIncludeGlobs().stream().map(LogService::globMatcher).toList();
    }

    private static PathMatcher globMatcher(String pattern) {
        try {
            return FileSystems.getDefault().getPathMatcher("glob:" + pattern);
        } catch (IllegalArgumentException | UnsupportedOperationException ex) {
            throw new LogAccessException("invalid glob pattern: " + pattern);
        }
    }

    /**
     * Log files are not guaranteed to be valid UTF-8; replacing undecodable bytes keeps a
     * single corrupt line from failing the whole call.
     */
    private static BufferedReader newReader(Path file) throws IOException {
        CharsetDecoder decoder = StandardCharsets.UTF_8.newDecoder()
                .onMalformedInput(CodingErrorAction.REPLACE)
                .onUnmappableCharacter(CodingErrorAction.REPLACE);
        return new BufferedReader(new InputStreamReader(Files.newInputStream(file), decoder));
    }

    private static int clamp(Integer value, int fallback, int min, int max) {
        int effective = (value == null) ? fallback : value;
        return Math.max(min, Math.min(max, effective));
    }

    /**
     * Lists log files under the configured root, newest first.
     *
     * @param pattern   optional glob; without a {@code /} it is matched against the file
     *                  name ({@code *.log}), otherwise against the path relative to the root
     *                  ({@code nginx/*.log}). When absent, {@code fileman.logs.include-globs} applies.
     * @param recursive whether to descend into sub-directories
     * @param limit     maximum number of files to return; clamped to
     *                  {@code fileman.logs.max-files}
     */
    public List<LogFileInfo> listFiles(String pattern, boolean recursive, Integer limit) {
        this.resolver.requireReadableRoot();
        int max = clamp(limit, this.properties.getMaxFiles(), 1, this.properties.getMaxFiles());
        PathMatcher matcher = optionalMatcher(pattern);
        try (Stream<Path> paths = Files.walk(this.resolver.root(), recursive ? Integer.MAX_VALUE : 1)) {
            return paths.filter(Files::isRegularFile)
                    .filter((path) -> matches(matcher, path))
                    .map(this::describe)
                    .filter(Objects::nonNull)
                    .sorted(Comparator.comparingLong(LogFileInfo::lastModifiedEpochMillis).reversed())
                    .limit(max)
                    .toList();
        } catch (IOException ex) {
            throw new LogAccessException("failed to list " + this.resolver.root() + ": " + ex.getMessage());
        }
    }

    /**
     * Returns the last {@code lines} lines of a file — the usual starting point when
     * investigating a live service.
     *
     * @param path  path relative to the configured log root
     * @param lines number of trailing lines; clamped to {@code fileman.logs.max-lines}
     */
    public LogContent tail(String path, Integer lines) {
        Path file = this.resolver.resolve(path);
        int count = clamp(lines, 100, 1, this.properties.getMaxLines());
        Deque<String> buffer = new ArrayDeque<>();
        long totalLines = 0;
        try (BufferedReader reader = newReader(file)) {
            String line;
            while ((line = reader.readLine()) != null) {
                totalLines++;
                if (buffer.size() == count) {
                    buffer.removeFirst();
                }
                buffer.addLast(line);
            }
        } catch (IOException ex) {
            throw new LogAccessException("failed to read " + path + ": " + ex.getMessage());
        }
        long firstLine = buffer.isEmpty() ? 0 : totalLines - buffer.size() + 1;
        return new LogContent(this.resolver.relativize(file), firstLine, buffer.size(), firstLine > 1,
                List.copyOf(buffer));
    }

    /**
     * Returns a window of lines starting at {@code fromLine}, for paging through a file
     * once {@link #tail} or {@link #search} has located the interesting region.
     *
     * @param path     path relative to the configured log root
     * @param fromLine 1-based line number to start at; values below 1 are treated as 1
     * @param maxLines window size; clamped to {@code fileman.logs.max-lines}
     */
    public LogContent read(String path, Long fromLine, Integer maxLines) {
        Path file = this.resolver.resolve(path);
        long from = (fromLine == null || fromLine < 1) ? 1 : fromLine;
        int count = clamp(maxLines, 200, 1, this.properties.getMaxLines());
        List<String> lines = new ArrayList<>(Math.min(count, 1024));
        boolean hasMore = false;
        try (BufferedReader reader = newReader(file)) {
            String line;
            long lineNumber = 0;
            while ((line = reader.readLine()) != null) {
                lineNumber++;
                if (lineNumber < from) {
                    continue;
                }
                if (lines.size() < count) {
                    lines.add(line);
                } else {
                    hasMore = true;
                    break;
                }
            }
        } catch (IOException ex) {
            throw new LogAccessException("failed to read " + path + ": " + ex.getMessage());
        }
        return new LogContent(this.resolver.relativize(file), lines.isEmpty() ? 0 : from, lines.size(), hasMore, lines);
    }

    /**
     * Searches the log directory for lines matching a query.
     *
     * @param query        literal text, or a regular expression when {@code regex} is true
     * @param regex        whether to treat {@code query} as a regular expression; defaults to
     *                     false
     * @param ignoreCase   whether matching is case-insensitive; defaults to true, which is
     *                     what log investigation almost always wants
     * @param pattern      optional file glob, same semantics as in {@link #listFiles}
     * @param contextLines lines of context to return on each side of a match; clamped to
     *                     {@code fileman.logs.max-context-lines}
     * @param maxMatches   match limit; clamped to {@code fileman.logs.max-matches}
     */
    public LogSearchResult search(String query, Boolean regex, Boolean ignoreCase, String pattern, Integer contextLines,
                                  Integer maxMatches) {
        this.resolver.requireReadableRoot();
        if (query == null || query.isEmpty()) {
            throw new LogAccessException("query must not be empty");
        }
        boolean asRegex = Boolean.TRUE.equals(regex);
        int flags = (ignoreCase == null || ignoreCase) ? Pattern.CASE_INSENSITIVE : 0;
        Pattern compiled;
        try {
            compiled = Pattern.compile(asRegex ? query : Pattern.quote(query), flags);
        } catch (PatternSyntaxException ex) {
            throw new LogAccessException("invalid regular expression: " + ex.getDescription());
        }

        int context = clamp(contextLines, 0, 0, this.properties.getMaxContextLines());
        int limit = clamp(maxMatches, 100, 1, this.properties.getMaxMatches());
        PathMatcher matcher = optionalMatcher(pattern);

        List<Path> candidates;
        try (Stream<Path> paths = Files.walk(this.resolver.root())) {
            candidates = paths.filter(Files::isRegularFile).filter((path) -> matches(matcher, path)).sorted().toList();
        } catch (IOException ex) {
            throw new LogAccessException("failed to walk " + this.resolver.root() + ": " + ex.getMessage());
        }

        List<LogSearchMatch> matches = new ArrayList<>();
        int scanned = 0;
        int skipped = 0;
        boolean truncated = false;
        for (Path file : candidates) {
            if (truncated) {
                break;
            }
            try {
                if (Files.size(file) > this.properties.getMaxFileSizeBytes()) {
                    skipped++;
                    continue;
                }
            } catch (IOException ex) {
                skipped++;
                continue;
            }
            scanned++;
            truncated = searchFile(file, compiled, context, limit, matches);
        }
        return new LogSearchResult(query, asRegex, scanned, skipped, matches.size(), truncated, matches);
    }

    /**
     * Scans one file, appending matches in line order.
     *
     * @return true when the overall match limit has been reached
     */
    private boolean searchFile(Path file, Pattern pattern, int context, int limit, List<LogSearchMatch> matches) {
        String relative = this.resolver.relativize(file);
        Deque<String> before = new ArrayDeque<>();
        List<PendingMatch> pending = new ArrayList<>();
        try (BufferedReader reader = newReader(file)) {
            String line;
            long lineNumber = 0;
            while ((line = reader.readLine()) != null) {
                lineNumber++;
                // Feed the current line as trailing context to matches still waiting for it.
                for (Iterator<PendingMatch> iterator = pending.iterator(); iterator.hasNext(); ) {
                    PendingMatch match = iterator.next();
                    match.after.add(line);
                    if (match.after.size() >= context) {
                        matches.add(match.toMatch(relative));
                        iterator.remove();
                    }
                }
                boolean roomLeft = matches.size() + pending.size() < limit;
                if (roomLeft && pattern.matcher(line).find()) {
                    if (context == 0) {
                        matches.add(new LogSearchMatch(relative, lineNumber, line, List.of(), List.of()));
                    } else {
                        pending.add(new PendingMatch(lineNumber, line, List.copyOf(before)));
                    }
                }
                if (matches.size() + pending.size() >= limit && pending.isEmpty()) {
                    break;
                }
                if (context > 0) {
                    if (before.size() == context) {
                        before.removeFirst();
                    }
                    before.addLast(line);
                }
            }
        } catch (IOException ex) {
            logger.warn("skipping unreadable log file {}: {}", relative, ex.getMessage());
        }
        // Matches close to the end of the file never got their full trailing context.
        for (PendingMatch match : pending) {
            matches.add(match.toMatch(relative));
        }
        return matches.size() >= limit;
    }

    private LogFileInfo describe(Path path) {
        try {
            BasicFileAttributes attributes = Files.readAttributes(path, BasicFileAttributes.class);
            long modified = attributes.lastModifiedTime().toMillis();
            return new LogFileInfo(this.resolver.relativize(path), attributes.size(), modified,
                    Instant.ofEpochMilli(modified).toString());
        } catch (IOException ex) {
            logger.debug("skipping unreadable entry {}: {}", path, ex.getMessage());
            return null;
        }
    }

    /**
     * A pattern without a separator is matched against the file name, which is what
     * {@code *.log} intuitively means; anything else is matched against the relative path.
     */
    private boolean matches(PathMatcher matcher, Path path) {
        Path relative = Path.of(this.resolver.relativize(path));
        if (matcher != null) {
            return matcher.matches(relative) || matcher.matches(relative.getFileName());
        }
        return this.includeMatchers.stream()
                .anyMatch((include) -> include.matches(relative) || include.matches(relative.getFileName()));
    }

    private PathMatcher optionalMatcher(String pattern) {
        return (pattern == null || pattern.isBlank()) ? null : globMatcher(pattern);
    }

    /**
     * A match whose trailing context has not been read yet.
     */
    private static final class PendingMatch {

        private final long lineNumber;

        private final String line;

        private final List<String> before;

        private final List<String> after = new ArrayList<>();

        private PendingMatch(long lineNumber, String line, List<String> before) {
            this.lineNumber = lineNumber;
            this.line = line;
            this.before = before;
        }

        private LogSearchMatch toMatch(String path) {
            return new LogSearchMatch(path, this.lineNumber, this.line, this.before, List.copyOf(this.after));
        }

    }

}
