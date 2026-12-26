// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.jbp201.slateport;

import android.content.Context;
import android.graphics.*;
import android.view.View;
import java.util.Random;

/** A vector dusk scene, drawn only on invalidation. No bitmap assets or animation loop. */
final class CoastView extends View {
    static final int SHORE = 0xff10242f;
    private final Paint pen = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();
    private final Picture coast = new Picture();

    CoastView(Context c) { super(c); }

    private void silhouette(Canvas c, int color, float... points) {
        path.reset();
        path.moveTo(points[0], points[1]);
        for (int i = 2; i < points.length; i += 2) path.lineTo(points[i], points[i + 1]);
        path.close();
        pen.setColor(color);
        c.drawPath(path, pen);
    }

    private void wash(Canvas c, int top, int bottom, int... colors) {
        pen.setShader(new LinearGradient(0, top, 0, bottom, colors, null, Shader.TileMode.CLAMP));
        c.drawRect(0, top, 800, bottom, pen);
        pen.setShader(null);
    }

    @Override protected void onSizeChanged(int w, int h, int oldW, int oldH) {
        super.onSizeChanged(w, h, oldW, oldH);
        if (w == 0 || h == 0) return;
        drawCoast(coast.beginRecording(w, h), w / 800f, h / 600f);
        coast.endRecording();
    }

    @Override protected void onDraw(Canvas c) {
        if (getWidth() > 0 && getHeight() > 0) c.drawPicture(coast);
    }

    private void drawCoast(Canvas c, float sx, float sy) {
        // Stretch the coastline to the frame, keeping the sun and beacon in proportion.
        float unit = Math.min(sx, sy);
        c.scale(sx, sy);
        wash(c, 0, 360, 0xff0c2a3c, 0xff165068, 0xff65989c, 0xffffb687);
        c.save();
        c.translate(577, 272);
        c.scale(unit / sx, unit / sy);
        pen.setShader(new RadialGradient(0, 0, 255, 0xbaffaf74, 0x00ffc182, Shader.TileMode.CLAMP));
        c.drawCircle(0, 0, 255, pen);
        pen.setShader(null);
        pen.setColor(0xffffe1ad);
        c.drawCircle(0, 0, 61, pen);
        c.restore();

        silhouette(c, 0xff828789, 0,261, 87,237, 194,287, 221,282, 277,302, 370,252, 384,255,
                447,297, 480,289, 545,323, 588,331, 669,286, 715,277, 800,228, 800,360, 0,360);
        silhouette(c, 0xff476b77, 0,230, 93,270, 141,270, 210,306, 288,321, 367,301,
                425,329, 472,336, 519,358, 618,339, 685,313, 717,313, 800,261, 800,360, 0,360);
        wash(c, 358, 600, 0xff88b4ad, 0xff317483, 0xff164055);
        Random rand = new Random(227);
        for (int i = 0; i < 210; i++) {
            float depth = rand.nextFloat();
            float y = 360 + depth * 195;
            float x = i < 150 ? rand.nextInt(800) : 577 + (rand.nextFloat() - .5f) * (60 + depth * 110);
            float half = 2 + rand.nextFloat() * (8 + depth * 27);
            pen.setColor(Math.abs(x - 577) < 37 + depth * 55 ? 0xaaffd19c : 0x507ed0c2);
            c.drawOval(x - half, y, x + half, y + 1 + 2 * depth, pen);
        }

        silhouette(c, 0xff245162, 0,275, 42,282, 84,310, 122,316, 165,344, 261,355, 292,367,
                372,374, 411,386, 454,390, 480,397, 0,402);
        silhouette(c, 0xff203f50, 800,304, 749,337, 724,341, 700,369, 671,375, 658,385,
                625,392, 603,402, 800,408);
        c.save();
        c.translate(224, 419);
        c.scale(unit / sx, unit / sy);
        silhouette(c, 0xff162f3d, -15,6, -9,-68, 9,-68, 15,6);
        silhouette(c, 0xffd9b099, 4,-67, 9,-67, 15,5, 7,5);
        pen.setColor(0xff102d3c);
        c.drawRect(-14, -72, 14, -66, pen);
        c.drawRect(-10, -86, 10, -72, pen);
        silhouette(c, 0xff102d3c, -14,-86, 0,-97, 14,-86);
        pen.setColor(0xffffdaa1);
        c.drawRect(-7, -84, 7, -74, pen);
        c.restore();
        silhouette(c, 0xff123442, 0,325, 33,344, 107,365, 132,389, 178,407, 214,412,
                239,411, 267,428, 315,436, 366,469, 441,484, 473,502, 0,525);
        silhouette(c, 0xff102937, 800,394, 764,415, 692,436, 653,470, 573,495,
                552,512, 482,530, 417,568, 282,600, 800,600);
        silhouette(c, SHORE, 0,427, 67,455, 117,493, 181,497, 253,540, 389,576, 450,600, 0,600);
        wash(c, 435, 600, 0x0010242f, 0x9010242f, SHORE);
    }
}
