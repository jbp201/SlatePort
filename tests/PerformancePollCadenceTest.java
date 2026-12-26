// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.jbp201.slateport;

public final class PerformancePollCadenceTest {
    private static int checks;

    private static void equal(long expected, long actual, String label) {
        checks++;
        if (expected != actual) throw new AssertionError(label + ": expected " + expected + ", got " + actual);
    }

    public static void main(String[] args) {
        PerformancePollCadence cadence = new PerformancePollCadence();
        equal(1_000, cadence.nextDelayMillis(false, true), "first quiet interval stays responsive");
        equal(5_000, cadence.nextDelayMillis(false, true), "second quiet interval backs off");
        equal(5_000, cadence.nextDelayMillis(false, true), "idle polling remains slow");
        equal(1_000, cadence.nextDelayMillis(true, true), "new frames restore live sampling");
        equal(1_000, cadence.nextDelayMillis(false, true), "flow reset requires two quiet intervals");
        equal(1_000, cadence.nextDelayMillis(false, false), "offline or screen-off remains responsive");
        equal(1_000, cadence.nextDelayMillis(false, true), "ineligible state resets idle history");
        equal(5_000, cadence.nextDelayMillis(false, true), "idle backoff resumes after quiet intervals");
        if (!cadence.updateFrameListener(true)) throw new AssertionError("idle registers frame wake once");
        checks++;
        if (cadence.updateFrameListener(true)) throw new AssertionError("idle listener is not registered twice");
        checks++;
        equal(1_000, cadence.nextDelayMillis(true, true), "frame recovery returns to fast sampling");
        if (!cadence.updateFrameListener(false)) throw new AssertionError("frame recovery removes idle listener");
        checks++;
        if (cadence.updateFrameListener(false)) throw new AssertionError("active state does not remove twice");
        checks++;
        equal(1_000, cadence.nextDelayMillis(false, true), "recovery starts a fresh quiet window");
        equal(5_000, cadence.nextDelayMillis(false, true), "recovery backs off again only after quiet");
        if (!cadence.updateFrameListener(true)) throw new AssertionError("second idle window registers again");
        checks++;
        if (!cadence.reset()) throw new AssertionError("reset reports listener for release");
        checks++;
        if (cadence.reset()) throw new AssertionError("reset does not release twice");
        checks++;
        equal(1_000, cadence.nextDelayMillis(false, true), "explicit reset restores fast first sample");
        System.out.println("Performance poll cadence passed (" + checks + " checks)");
    }
}
