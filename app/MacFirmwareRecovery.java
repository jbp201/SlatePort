// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.jbp201.slateport;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.zip.CRC32;

/** Removes only final member files whose expected size or CRC was checked and found wrong. */
final class MacFirmwareRecovery {
    interface Checksum {
        long crc(File file) throws IOException;
    }

    private static final class Damaged {
        final Path path;
        final String detail;

        Damaged(Path path, String detail) {
            this.path = path;
            this.detail = detail;
        }
    }

    private MacFirmwareRecovery() { }

    static List<String> removeCorrupt(File directory, String[] members, long[] sizes, long[] crcs,
                                      Checksum checksum) throws IOException {
        if (members.length != sizes.length || members.length != crcs.length)
            throw new IllegalArgumentException("26C91 member metadata length mismatch");
        Path folder = directory.toPath();
        if (Files.notExists(folder, LinkOption.NOFOLLOW_LINKS)) return Collections.emptyList();
        if (!Files.isDirectory(folder, LinkOption.NOFOLLOW_LINKS))
            throw new IOException("26C91 firmware path is not a directory; left untouched");

        Set<String> names = new HashSet<>();
        List<Damaged> damaged = new ArrayList<>();
        for (int i = 0; i < members.length; i++) {
            String name = basename(members[i]);
            if (name.isEmpty() || ".".equals(name) || "..".equals(name) || !names.add(name))
                throw new IOException("26C91 member path is invalid or duplicated");
            Path file = folder.resolve(name);
            for (String suffix : new String[] {"", ".part", ".part.chunks", ".part.chunks.new", ".part.inflated"}) {
                Path entry = folder.resolve(name + suffix);
                if (Files.notExists(entry, LinkOption.NOFOLLOW_LINKS)) continue;
                if (!Files.isRegularFile(entry, LinkOption.NOFOLLOW_LINKS))
                    throw new IOException("26C91 component has a non-regular entry; left untouched: "
                            + name + suffix);
            }
            if (Files.notExists(file, LinkOption.NOFOLLOW_LINKS)) continue;
            long actualSize = Files.size(file);
            if (actualSize != sizes[i]) {
                damaged.add(new Damaged(file, name + " (size " + actualSize + "/" + sizes[i] + ")"));
            } else if (checksum.crc(file.toFile()) != crcs[i]) {
                damaged.add(new Damaged(file, name + " (CRC32 mismatch)"));
            }
        }

        // Do not change any member until every existing target has been classified safely.
        List<String> removed = new ArrayList<>(damaged.size());
        for (Damaged item : damaged) {
            if (!Files.isRegularFile(item.path, LinkOption.NOFOLLOW_LINKS))
                throw new IOException("26C91 damaged component changed type; left untouched: " + item.detail);
            try {
                Files.delete(item.path);
            } catch (IOException error) {
                throw new IOException("26C91 damaged component could not be removed; left other files untouched: "
                        + item.detail, error);
            }
            removed.add(item.detail);
        }
        return removed;
    }

    static long crc(File file) throws IOException {
        CRC32 crc = new CRC32();
        byte[] buffer = new byte[64 << 10];
        try (InputStream input = new FileInputStream(file)) {
            for (int count; (count = input.read(buffer)) > 0; ) crc.update(buffer, 0, count);
        }
        return crc.getValue();
    }

    private static String basename(String member) {
        int slash = Math.max(member.lastIndexOf('/'), member.lastIndexOf('\\'));
        return member.substring(slash + 1);
    }
}
