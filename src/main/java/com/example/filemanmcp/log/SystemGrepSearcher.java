package com.example.filemanmcp.log;

import com.example.filemanmcp.config.LogsProperties;
import com.example.filemanmcp.log.model.LogSearchMatch;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.CharsetDecoder;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.*;
import java.util.concurrent.TimeUnit;

/**
 * Search delegated to the system {@code grep} and {@code zgrep} binaries.
 *
 * <p>
 * This is the one place in the project that starts an external process, and it is allowed
 * to because {@code grep} on a multi-gigabyte log beats a JVM scan by a wide margin. The
 * concession is fenced in tightly:
 * <ul>
 * <li><b>No shell.</b> The command is built as an argument list and handed to
 * {@link ProcessBuilder}, so there is no shell to interpret metacharacters. A query
 * containing {@code ; rm -rf /} is just a string grep looks for.</li>
 * <li><b>No option injection.</b> The query is passed via {@code -e} and the file after
 * {@code --}, so neither can be mistaken for a flag however it starts.</li>
 * <li><b>One file per invocation, with {@code -h}.</b> grep is told <em>not</em> to print
 * file names, which removes any need to parse a path out of its output — the path is
 * already known. It also keeps results in exactly the order the files were given.</li>
 * <li><b>Bounded.</b> Every invocation gets {@code -m} (the remaining match budget) and is
 * killed after {@code fileman.logs.grep-timeout}.</li>
 * <li><b>Read-only.</b> grep and zgrep do not modify their input, which is why these two
 * and no others are permitted.</li>
 * </ul>
 *
 * <p>
 * When the binary is absent — every Windows host, most minimal containers —
 * {@link #available()} reports false and {@code LogService} silently uses
 * {@link JavaLogSearcher} instead. Nothing fails; the search is just slower.
 */
@Component
class SystemGrepSearcher implements LogSearcher {

    private static final Logger logger = LoggerFactory.getLogger(SystemGrepSearcher.class);

    /**
     * grep's own separator between non-adjacent context groups.
     */
    private static final String GROUP_SEPARATOR = "--";

    private final LogPathResolver resolver;

    private final LogsProperties properties;

    /**
     * Result of probing for the binary; computed once, on first use.
     */
    private volatile Boolean binaryPresent;

    SystemGrepSearcher(LogPathResolver resolver, LogsProperties properties) {
        this.resolver = resolver;
        this.properties = properties;
    }

    /**
     * Reads the merged stdout/stderr of the process until it closes. stderr is merged in on
     * purpose: unparseable lines are skipped when parsing, and on a hard failure the
     * collected text is what makes the error message useful.
     */
    private static void readInto(Process process, List<String> sink) {
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(process.getInputStream(),
                lenientDecoder()))) {
            String line;
            while ((line = reader.readLine()) != null) {
                sink.add(line);
            }
        } catch (IOException ex) {
            // The stream is closed when the process is killed; nothing useful is left to read.
            logger.debug("stopped reading grep output: {}", ex.getMessage());
        }
    }

    private static void flushAll(List<PendingMatch> pending, List<LogSearchMatch> matches, String relative) {
        for (PendingMatch match : pending) {
            matches.add(match.toMatch(relative));
        }
        pending.clear();
    }

    private static CharsetDecoder lenientDecoder() {
        return StandardCharsets.UTF_8.newDecoder()
                .onMalformedInput(CodingErrorAction.REPLACE)
                .onUnmappableCharacter(CodingErrorAction.REPLACE);
    }

    private static void drain(Process process) throws IOException {
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(process.getInputStream(),
                lenientDecoder()))) {
            while (reader.readLine() != null) {
                // discarded: we only care about the exit code
            }
        }
    }

    @Override
    public String engine() {
        return "grep";
    }

    @Override
    public boolean available() {
        Boolean cached = this.binaryPresent;
        if (cached == null) {
            synchronized (this) {
                if (this.binaryPresent == null) {
                    this.binaryPresent = probe();
                }
                cached = this.binaryPresent;
            }
        }
        return cached;
    }

    /**
     * Runs {@code grep --version} once to find out whether the binary exists at all.
     */
    private boolean probe() {
        String command = this.properties.getGrepCommand();
        try {
            Process process = new ProcessBuilder(command, "--version").redirectErrorStream(true).start();
            drain(process);
            boolean finished = process.waitFor(5, TimeUnit.SECONDS);
            if (!finished) {
                process.destroyForcibly();
                logger.info("'{} --version' did not finish; falling back to the Java log searcher", command);
                return false;
            }
            boolean ok = process.exitValue() == 0;
            logger.info(ok ? "using system '{}' for log search" : "'{}' returned a non-zero exit code; "
                                                                  + "falling back to the Java log searcher", command);
            return ok;
        } catch (IOException ex) {
            logger.info("'{}' is not available ({}); using the Java log searcher", command, ex.getMessage());
            return false;
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            return false;
        }
    }

    @Override
    public List<LogSearchMatch> search(List<Path> files, SearchSpec spec) {
        List<LogSearchMatch> matches = new ArrayList<>();
        for (Path file : files) {
            int remaining = spec.maxMatches() - matches.size();
            if (remaining <= 0) {
                break;
            }
            matches.addAll(searchFile(file, spec, remaining));
        }
        // The last file may have overshot the global budget by design: -m caps per file.
        return (matches.size() <= spec.maxMatches()) ? matches : List.copyOf(matches.subList(0, spec.maxMatches()));
    }

    private List<LogSearchMatch> searchFile(Path file, SearchSpec spec, int remaining) {
        String relative = this.resolver.relativize(file);
        List<String> command = buildCommand(file, spec, remaining);
        List<String> output = Collections.synchronizedList(new ArrayList<>());
        int exitCode;
        try {
            Process process = new ProcessBuilder(command).redirectErrorStream(true).start();
            // The output is drained on a separate thread. Reading it inline would block
            // until the process exits, which would quietly defeat the timeout on a huge
            // file that produces no matches and therefore no output.
            Thread drainer = Thread.ofVirtual().start(() -> readInto(process, output));
            if (!process.waitFor(this.properties.getGrepTimeout().toMillis(), TimeUnit.MILLISECONDS)) {
                process.destroyForcibly();
                drainer.join(1000);
                throw new LogAccessException("search of " + relative + " timed out after "
                        + this.properties.getGrepTimeout() + "; narrow the query or raise fileman.logs.grep-timeout");
            }
            drainer.join(5000);
            exitCode = process.exitValue();
        } catch (IOException ex) {
            throw new LogAccessException("failed to run " + command.get(0) + ": " + ex.getMessage());
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new LogAccessException("search of " + relative + " was interrupted");
        }

        // grep's contract: 0 = matched, 1 = no match, anything else = real failure.
        if (exitCode == 1) {
            return List.of();
        }
        if (exitCode != 0) {
            List<String> snapshot = List.copyOf(output);
            throw new LogAccessException(command.get(0) + " failed on " + relative + " (exit " + exitCode + "): "
                    + String.join(" / ", snapshot.subList(0, Math.min(snapshot.size(), 3))));
        }
        return parse(List.copyOf(output), relative, spec.contextLines());
    }

    private List<String> buildCommand(Path file, SearchSpec spec, int remaining) {
        List<String> command = new ArrayList<>();
        command.add(LogReaders.isGzip(file) ? this.properties.getZgrepCommand() : this.properties.getGrepCommand());
        command.add("-h");                        // never print the file name; we already know it
        command.add("-n");                        // line numbers, which the callers need
        command.add("--binary-files=text");       // a stray NUL byte must not hide the rest of the file
        command.add(spec.regex() ? "-E" : "-F");  // extended regex, or fixed string
        if (spec.ignoreCase()) {
            command.add("-i");
        }
        if (spec.contextLines() > 0) {
            command.add("-C");
            command.add(Integer.toString(spec.contextLines()));
        }
        command.add("-m");
        command.add(Integer.toString(remaining));
        command.add("-e");
        command.add(spec.query());
        command.add("--");
        command.add(file.toString());
        return command;
    }

    /**
     * Turns grep's {@code -n -C} output into matches.
     *
     * <p>
     * grep marks a matching line with {@code 42:text} and a context line with
     * {@code 41-text}, and prints {@code --} between groups that are not adjacent. The
     * bookkeeping below mirrors {@link JavaLogSearcher} exactly — including the case of two
     * matches close enough that each appears in the other's context — so switching engines
     * does not change the answer.
     */
    private List<LogSearchMatch> parse(List<String> output, String relative, int context) {
        List<LogSearchMatch> matches = new ArrayList<>();
        List<PendingMatch> pending = new ArrayList<>();
        Deque<String> recent = new ArrayDeque<>();
        for (String raw : output) {
            if (GROUP_SEPARATOR.equals(raw)) {
                // A gap: nothing that follows is adjacent, so no pending match can grow.
                flushAll(pending, matches, relative);
                recent.clear();
                continue;
            }
            ParsedLine parsed = ParsedLine.of(raw);
            if (parsed == null) {
                logger.debug("ignoring unparseable grep output line for {}: {}", relative, raw);
                continue;
            }
            for (Iterator<PendingMatch> iterator = pending.iterator(); iterator.hasNext(); ) {
                PendingMatch match = iterator.next();
                match.after.add(parsed.text());
                if (match.after.size() >= context) {
                    matches.add(match.toMatch(relative));
                    iterator.remove();
                }
            }
            if (parsed.match()) {
                if (context == 0) {
                    matches.add(new LogSearchMatch(relative, parsed.lineNumber(), parsed.text(), List.of(), List.of()));
                } else {
                    pending.add(new PendingMatch(parsed.lineNumber(), parsed.text(), List.copyOf(recent)));
                }
            }
            if (context > 0) {
                if (recent.size() == context) {
                    recent.removeFirst();
                }
                recent.addLast(parsed.text());
            }
        }
        flushAll(pending, matches, relative);
        return matches;
    }

    /**
     * One line of grep output: a line number, the separator that says whether it matched,
     * and the text.
     */
    private record ParsedLine(long lineNumber, boolean match, String text) {

        /**
         * @return the parsed line, or null when the text is not grep output at all — a
         * warning grep wrote to stderr, for instance
         */
        static ParsedLine of(String raw) {
            int index = 0;
            while (index < raw.length() && Character.isDigit(raw.charAt(index))) {
                index++;
            }
            if (index == 0 || index >= raw.length()) {
                return null;
            }
            char separator = raw.charAt(index);
            if (separator != ':' && separator != '-') {
                return null;
            }
            try {
                return new ParsedLine(Long.parseLong(raw.substring(0, index)), separator == ':',
                        raw.substring(index + 1));
            } catch (NumberFormatException ex) {
                return null;
            }
        }

    }

    /**
     * A match whose trailing context has not been seen yet.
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
