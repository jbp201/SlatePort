// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.jbp201.slateport;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;

/** Called after preparation in a fresh staging tree, before the first boot. */
final class MacDefaults {
    private static final String XML = "<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n"
        + "<plist version=\"1.0\"><dict>"
        + "<key>AppleLanguages</key><array><string>zh-Hans-CN</string><string>en-US</string></array>"
        + "<key>AppleLocale</key><string>zh_CN</string>"
        + "</dict></plist>\n";

    static boolean seed(File staging) throws IOException {
        Path base = staging.toPath().toRealPath();
        Path prefs = base.resolve("Users/darwin/Library/Preferences");
        if (!Files.isDirectory(prefs, LinkOption.NOFOLLOW_LINKS) || !base.equals(base.toRealPath())
                || !prefs.equals(prefs.toRealPath())) return false;
        Path out = prefs.resolve(".GlobalPreferences.plist");
        if (Files.exists(out,LinkOption.NOFOLLOW_LINKS)) return false;
        Path temp = Files.createTempFile(prefs,"slate-locale-", ".tmp");
        try {
            Files.write(temp, XML.getBytes(StandardCharsets.UTF_8));
            Files.move(temp, out);
            return true;
        } catch (FileAlreadyExistsException keepExisting) {
            return false;
        } finally { Files.deleteIfExists(temp); }
    }
}
