package com.example.filemanmcp.log;

import com.example.filemanmcp.log.model.LogSearchMatch;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.io.BufferedReader;
import java.io.IOException;
import java.nio.file.Path;
import java.util.*;
import java.util.regex.Pattern;

/**
 * The portable search engine: a streaming scan in pure Java.
 *
 * <p>
 * Always available, so it is the fallback whenever {@code grep} is not on the host — which
 * includes every Windows developer machine, and therefore the build. It reads line by line
 * with a bounded ring buffer for leading context, so memory is bounded by
 * {@code contextLines} rather than by file size, and it decompresses {@code *.gz}
 * transparently via {@link LogReaders}.
 *
 * <p>
 * An unreadable file is logged and skipped rather than failing the search: on a live
 * machine a log can be rotated out from under the scan, and that is not a reason to lose
 * the matches already found.
 */
@Component
class JavaLogSearcher implements LogSearcher {

    private static final Logger logger = LoggerFactory.getLogger(JavaLogSearcher.class);

    private final LogPathResolver resolver;

    JavaLogSearcher(LogPathResolver resolver) {
        this.resolver = resolver;
    }

    private static Pattern compile(SearchSpec spec) {
        int flags = spec.ignoreCase() ? Pattern.CASE_INSENSITIVE : 0;
        return Pattern.compile(spec.regex() ? spec.query() : Pattern.quote(spec.query()), flags);
    }

    @Override
    public String engine() {
        return "java";
    }

    @Override
    public boolean available() {
        return true;
    }

    @Override
    public List<LogSearchMatch> search(List<Path> files, SearchSpec spec) {
        Pattern pattern = compile(spec);
        List<LogSearchMatch> matches = new ArrayList<>();
        for (Path file : files) {
            if (matches.size() >= spec.maxMatches()) {
                break;
            }
            searchFile(file, pattern, spec, matches);
        }
        return matches;
    }

    /**
     * Scans one file, appending matches in line order.
     */
    private void searchFile(Path file, Pattern pattern, SearchSpec spec, List<LogSearchMatch> matches) {
        String relative = this.resolver.relativize(file);
        int context = spec.contextLines();
        int limit = spec.maxMatches();
        Deque<String> before = new ArrayDeque<>();
        List<PendingMatch> pending = new ArrayList<>();
        try (BufferedReader reader = LogReaders.newReader(file)) {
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
