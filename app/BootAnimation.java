// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.jbp201.slateport;

import android.graphics.*;

final class BootAnimation {
    static final float INTRO = 1.4f, WIDTH = 108, TOP = 0, BOTTOM = 108;
    final Paint ink = new Paint(Paint.ANTI_ALIAS_FLAG);
    final Path ridge = new Path(), glint = new Path();
    BootAnimation() {
        ridge.moveTo(25,61); ridge.lineTo(54,26); ridge.lineTo(66,40); ridge.lineTo(47,61); ridge.close();
        glint.moveTo(29,71); glint.lineTo(54,71); glint.lineTo(74,46); glint.lineTo(83,57);
        glint.lineTo(64,81); glint.lineTo(38,81); glint.close();
    }
    void draw(Canvas c, float x, float y, float unit, float t) {
        int saved = c.save();
        c.translate(x - 54 * unit, y); c.scale(unit,unit);
        ink.setColor(0xff6cd8b8); c.drawPath(ridge, ink);
        ink.setColor(0xffeffbf7); c.drawPath(glint, ink);
        ink.setColor(0xfff6bb87); c.drawCircle(73, 33+14*(float)Math.exp(-3*t), 6, ink);
        c.restoreToCount(saved);
    }
}
