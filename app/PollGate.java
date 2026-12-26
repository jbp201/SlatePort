// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.jbp201.slateport;

/** Keeps one delayed poll in flight across Activity resume events. */
final class PollGate {
    private boolean scheduled;

    boolean schedule() {
        if (scheduled) return false;
        scheduled = true;
        return true;
    }

    void fired() { scheduled = false; }
    void cancel() { scheduled = false; }
}
