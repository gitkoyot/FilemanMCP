package com.example.filemanmcp.system.model;

import io.swagger.v3.oas.annotations.media.Schema;

/**
 * One mounted file system and how full it is.
 *
 * <p>
 * Note the difference between {@code usableBytes} and {@code totalBytes - usedBytes}: most
 * file systems reserve a slice for root, so the space a normal process can actually write is
 * the smaller {@code usableBytes}. Both are reported because a disk that looks 95% full but
 * has zero usable bytes left behaves very differently from one that does not.
 *
 * <p>
 * {@code inodeUsedPercent} matters more often than people expect: a file system with free
 * space but no free inodes fails writes with the same {@code ENOSPC} as a full one, and a log
 * directory full of tiny rotated files is a classic way to get there.
 *
 * @param name                 device or volume name
 * @param mount                mount point
 * @param type                 file system type, e.g. {@code ext4}, {@code xfs}, {@code NTFS}
 * @param totalBytes           total size
 * @param usableBytes          bytes an unprivileged process can still write
 * @param usedBytes            total minus free, matching the "Used" column of {@code df}
 * @param usedPercent          used share of total, 0–100
 * @param totalInodes          total inodes, 0 where the OS does not report them
 * @param freeInodes           free inodes
 * @param inodeUsedPercent     used share of inodes, 0–100, or 0 when not reported
 * @param containsLogDirectory whether the configured log directory lives on this file
 *                             system — the one line that connects a full disk to this agent's own job
 */
@Schema(description = "A mounted file system and its space and inode usage.")
public record FileStoreInfo(@Schema(description = "Device or volume name.", example = "/dev/nvme0n1p2") String name,

                            @Schema(description = "Mount point.", example = "/") String mount,

                            @Schema(description = "File system type.", example = "ext4") String type,

                            @Schema(description = "Total size in bytes.", example = "107374182400") long totalBytes,

                            @Schema(description = "Bytes an unprivileged process can still write.",
                                    example = "5368709120") long usableBytes,

                            @Schema(description = "Used bytes, as df reports them.",
                                    example = "96636764160") long usedBytes,

                            @Schema(description = "Used share of total, 0-100.", example = "90.0") double usedPercent,

                            @Schema(description = "Total inodes; 0 when not reported.",
                                    example = "6553600") long totalInodes,

                            @Schema(description = "Free inodes.", example = "5900000") long freeInodes,

                            @Schema(description = "Used share of inodes, 0-100.", example = "9.97") double inodeUsedPercent,

                            @Schema(description = "Whether the configured log directory is on this file system.")
                            boolean containsLogDirectory) {
}
