package com.example.filemanmcp.log;

import lombok.experimental.UtilityClass;

import java.io.*;
import java.nio.charset.CharsetDecoder;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;
import java.util.zip.GZIPInputStream;

/**
 * Opening a log file for reading, in the one way this project does it.
 *
 * <p>
 * Two decisions live here, and both are deliberate:
 * <ul>
 * <li><b>{@code *.gz} is decompressed transparently.</b> Rotated logs are the ones you
 * usually need when investigating something that already happened, and a search that finds
 * a hit in {@code app.log.1.gz} is useless if the read tool then cannot open it.</li>
 * <li><b>Undecodable bytes are replaced, not rejected.</b> Log files routinely contain
 * bytes that are not valid UTF-8 — truncated writes, mixed encodings, embedded binary. A
 * single corrupt line must not fail an entire investigation.</li>
 * </ul>
 */
@UtilityClass
class LogReaders {

    /**
     * @return true when the file name marks it as gzip-compressed
     */
    static boolean isGzip(Path file) {
        return file.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(".gz");
    }

    /**
     * Opens a reader over the file's <em>logical</em> lines, decompressing gzip on the fly.
     * The caller closes it.
     */
    static BufferedReader newReader(Path file) throws IOException {
        CharsetDecoder decoder = StandardCharsets.UTF_8.newDecoder()
                .onMalformedInput(CodingErrorAction.REPLACE)
                .onUnmappableCharacter(CodingErrorAction.REPLACE);
        InputStream in = new BufferedInputStream(Files.newInputStream(file));
        if (isGzip(file)) {
            in = new GZIPInputStream(in);
        }
        return new BufferedReader(new InputStreamReader(in, decoder));
    }

}
