// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.jbp201.slateport;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.hardware.input.InputManager;
import android.view.*;
import android.widget.*;
import java.util.ArrayList;

/** Only examines current Android capabilities. Never reads keys, strokes or device IDs into logs. */
final class TabletInput implements InputManager.InputDeviceListener {
    private final InputManager manager;
    private final Activity host;
    private final TextView status;
    private String detail;
    TabletInput(Activity host, TextView status) {
        this.host=host;
        this.status=status;
        manager=host.getSystemService(InputManager.class);
    }
    void start() { manager.registerInputDeviceListener(this,null); refresh(); }
    void stop() { manager.unregisterInputDeviceListener(this); }
    @Override public void onInputDeviceAdded(int id) { refresh(); }
    @Override public void onInputDeviceChanged(int id) { refresh(); }
    @Override public void onInputDeviceRemoved(int id) { refresh(); }
    private void refresh() {
        boolean screen=false, keyboard=false, pad=false, mouse=false, pen=false;
        ArrayList<String> names=new ArrayList<>();
        for (int id : manager.getInputDeviceIds()) {
            InputDevice d = manager.getInputDevice(id);
            if (d==null || d.isVirtual() || !d.isEnabled()) continue;
            screen |= d.supportsSource(InputDevice.SOURCE_TOUCHSCREEN);
            pen |= d.supportsSource(InputDevice.SOURCE_STYLUS);
            boolean k=d.getKeyboardType()==InputDevice.KEYBOARD_TYPE_ALPHABETIC &&
                d.supportsSource(InputDevice.SOURCE_KEYBOARD);
            boolean p=d.supportsSource(InputDevice.SOURCE_TOUCHPAD);
            boolean m=!p && (d.supportsSource(InputDevice.SOURCE_MOUSE) ||
                               d.supportsSource(InputDevice.SOURCE_MOUSE_RELATIVE));
            keyboard |= k; pad |= p; mouse |= m;
            if (k || p || m) names.add(d.getName());
        }
        ArrayList<String> labels=new ArrayList<>();
        if(screen) labels.add("触屏");
        if(keyboard) labels.add("键盘");
        if(pad) labels.add("触控板");
        if(mouse) labels.add("鼠标");
        status.setText(labels.isEmpty() ? "尚未识别输入设备" : "已识别  "+String.join("  ·  ",labels));
        detail=(names.isEmpty()?"未检测到外接键鼠":String.join("\n",names))
            +"\n\n"+(pen?"检测到手写笔感应层，无法据此确认已连接笔。":"未检测到手写笔输入能力。")
            +"\n手写笔在平板内屏可作为指针使用。暂不传递绘画压感和倾角。"
            +"\n\n外接触控板与鼠标使用安卓指针事件。三指切换、系统键等可能由安卓处理。"
            +"\n\n可单独切换内屏手指操作方式，外接鼠标保持独立。";
    }
    void show() {
        refresh();
        new AlertDialog.Builder(host).setTitle("输入设备").setMessage(detail)
            .setNegativeButton("关闭",null)
            .setPositiveButton("手指操作方式",(dlg,i)->choose()).show();
    }
    private void choose() {
        android.content.SharedPreferences p=host.getSharedPreferences("panel",Context.MODE_PRIVATE);
        MacTouchMode[] modes={MacTouchMode.TOUCHSCREEN,MacTouchMode.TRACKPAD,MacTouchMode.MOUSE};
        int selected=java.util.Arrays.asList(modes).indexOf(MacTouchMode.get(p));
        new AlertDialog.Builder(host).setTitle("手指操作方式")
            .setSingleChoiceItems(new String[]{"直接触屏","相对触控板","绝对鼠标"},selected,
                (dlg,which)->{modes[which].select(p);dlg.dismiss();})
            .setNegativeButton("取消",null).show();
    }
}
