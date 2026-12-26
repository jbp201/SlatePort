// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.jbp201.slateport;

import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.style.ForegroundColorSpan;

import static io.github.jbp201.slateport.MacKeyMap.*;
import static io.github.jbp201.slateport.PanelLink.PAGE_KEYBOARD;

enum SlateShortcuts {
    SWITCH_APP("切换应用", "⌘Tab", HID_LGUI, HID_TAB),
    OVERVIEW("任务总览", "⌃↑", HID_LCTRL, HID_UP),
    NEXT_WINDOW("应用内切窗", "⌘`", HID_LGUI, charKey('`')),
    HIDE_APP("隐藏应用", "⌘H", HID_LGUI, charKey('h'));

    final String label;
    private final String chord;
    private final int modifier, key;

    SlateShortcuts(String label, String chord, int modifier, int key) {
        this.label = label;
        this.chord = chord;
        this.modifier = modifier;
        this.key = key;
    }

    CharSequence caption() {
        return new SpannableStringBuilder(label).append("  ")
                .append(chord, new ForegroundColorSpan(SlateActivity.MINT), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
    }

    void send(PanelLink link) {
        if (link == null) return;
        // These are guest commands. Option/Command swapping applies to physical keys only.
        // Queue both pairs under the same link lock, in reverse order on release.
        synchronized (link) {
            link.keyPair(PAGE_KEYBOARD, modifier, true, key, true);
            link.keyPair(PAGE_KEYBOARD, key, false, modifier, false);
        }
    }
}
