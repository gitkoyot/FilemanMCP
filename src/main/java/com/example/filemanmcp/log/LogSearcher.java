package com.example.filemanmcp.log;

import com.example.filemanmcp.log.model.LogSearchMatch;

import java.nio.file.Path;
import java.util.List;

/**
 * A search engine over an already-validated list of files.
 *
 * <p>
 * There are two implementations — {@link JavaLogSearcher} and {@link SystemGrepSearcher} —
 * and they are interchangeable: given the same files and the same {@link SearchSpec} they
 * return the same matches, in the same order, so which one runs is a performance decision
 * rather than a behavioural one. {@code LogService} picks; callers never do.
 *
 * <p>
 * Implementations receive paths that {@code LogService} has already walked and filtered.
 * They must not resolve caller input themselves.
 */
interface LogSearcher {

    /**
     * @return short identifier reported back to the caller in the search result, so it is
     * obvious which engine produced a given answer
     */
    String engine();

    /**
     * @return whether this engine can run on this host right now
     */
    boolean available();

    /**
     * Searches the given files in the order supplied.
     *
     * @param files existing, readable, size-checked regular files inside the log root
     * @param spec  validated and clamped search parameters
     * @return matches in file and line order, at most {@code spec.maxMatches()} of them
     */
    List<LogSearchMatch> search(List<Path> files, SearchSpec spec);

}
