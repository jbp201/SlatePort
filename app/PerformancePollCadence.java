// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.jbp201.slateport;

/** Keeps live frame-rate feedback responsive without waking the UI thread every second at idle. */
final class PerformancePollCadence {
    static final long ACTIVE_MS = 1_000;
    static final long IDLE_MS = 5_000;
    private static final int QUIET_SAMPLES_BEFORE_IDLE = 2;

    private int quietSamples;
    private boolean frameListenerRegistered;

    long nextDelayMillis(boolean frameFlowing, boolean idleEligible) {
        if (frameFlowing || !idleEligible) {
            quietSamples = 0;
            return ACTIVE_MS;
        }
        if (++quietSamples < QUIET_SAMPLES_BEFORE_IDLE) return ACTIVE_MS;
        return IDLE_MS;
    }

    boolean updateFrameListener(boolean enabled) {
        if (frameListenerRegistered == enabled) return false;
        frameListenerRegistered = enabled;
        return true;
    }

    boolean reset() {
        boolean wasRegistered = frameListenerRegistered;
        quietSamples = 0;
        frameListenerRegistered = false;
        return wasRegistered;
    }
}
