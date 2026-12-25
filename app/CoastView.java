// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.jbp201.slateport;

import android.content.Context;
import android.graphics.*;
import android.view.View;
import java.util.Random;

/** A vector dusk scene, drawn only on invalidation. No bitmap assets or animation loop. */
final class CoastView extends View {
    private final Paint pen = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();
    CoastView(Context c) { super(c); }
    private void ridge(Canvas c, int color, float... points) {
        path.reset(); path.moveTo(points[0], points[1]);
        for (int i=2; i<points.length; i+=2) path.lineTo(points[i],points[i+1]);
        path.lineTo(points[points.length-2],600); path.lineTo(points[0],600);
        path.close(); pen.setColor(color); c.drawPath(path,pen);
    }
    @Override protected void onDraw(Canvas c) {
        super.onDraw(c);
        c.scale(getWidth()/800f,getHeight()/600f);
        pen.setShader(new LinearGradient(0,0,0,600,new int[]{0xff0d3647,0xff427887,0xffecaf8d,0xff2b666f,0xff10242f},
                    new float[]{0,.32f,.576f,.59f,1},Shader.TileMode.CLAMP));
        c.drawRect(0,0,800,600,pen);
        pen.setShader(null);
        Random rand = new Random(227);
        pen.setColor(0x90ebfff8);
        for (int i=0;i<64;i++) c.drawCircle(rand.nextInt(800),rand.nextInt(217),.5f+rand.nextFloat()*1.3f,pen);
        pen.setShader(new RadialGradient(574,270,177,0x56ffc491,0x00f1b881,Shader.TileMode.CLAMP));
        c.drawCircle(574,270,177,pen); pen.setShader(null);
        float ratio = (getWidth()/800f)/(getHeight()/600f);
        pen.setColor(0xffffdea9); c.drawOval(505,270-69*ratio,643,270+69*ratio,pen);
        ridge(c,0xff7e8889,0,245,100,202,167,265,228,248,315,289,375,253,433,298,475,278,
                510,303,538,311,610,324,689,275,760,268,800,276);
        ridge(c,0xff416570,0,265,140,238,190,278,219,263,276,291,307,302,361,309,438,332,545,347,
                640,319,721,289,800,237);
        pen.setShader(new LinearGradient(0,343,0,600,0xff83aea7,0xff143340,Shader.TileMode.CLAMP));
        c.drawRect(0,343,800,600,pen); pen.setShader(null);
        for (int i=0;i<200;i++) {
            int y=345+rand.nextInt(245);
            float x=rand.nextInt(800);
            pen.setColor(Math.abs(x-560)<30+(y-340)*0.32 ? 0x9affd2a2 : 0x405bd5c9);
            c.drawRect(x,y,x+rand.nextInt(44)+1,y+rand.nextFloat()*3,pen);
        }
        ridge(c,0xff1f4752,0,229,72,248,140,289,201,290,255,324,300,340,384,356,478,369,0,395);
        ridge(c,0xff1b3947,800,264,720,312,693,349,636,362,622,372,800,389);
        ridge(c,0xff102f3a,0,301,125,350,164,391,286,414,362,456,475,491,525,556,688,600,0,600);
        ridge(c,0xff102732,800,371,730,399,676,444,608,470,530,509,405,559,312,600,800,600);
        pen.setShader(new LinearGradient(0,308,0,600,0x00112631,0xf610202a,Shader.TileMode.CLAMP));
        c.drawRect(0,308,800,600,pen); pen.setShader(null);
    }
}
