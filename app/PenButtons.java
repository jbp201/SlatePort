// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.jbp201.slateport;

/** Android MotionEvent BUTTON_STYLUS_PRIMARY and SECONDARY are 32 and 64. */
final class PenButtons {
    static int mask(boolean tip, int state, boolean released) {
        if (released) return 0;
        if ((state & 32) != 0) return 2;
        if ((state & 64) != 0) return 4;
        return tip ? 1 : 0;
    }
}
