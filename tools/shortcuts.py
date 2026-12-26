# SPDX-License-Identifier: GPL-3.0-or-later
"""Add a switchable window row to MacControls without moving IME focus."""


def inject(s, sub):
    # Keep the main bar and its two alternate rows on the same touch grid.
    s = sub(s, "private TextView keyChip(String label, OnClickListener click)",
            "private TextView keyChip(CharSequence label, OnClickListener click)")
    anchor = "        tv.setGravity(Gravity.CENTER);"
    s = sub(s, anchor, anchor + """
        tv.setMinWidth(dp(48));
        tv.setMinHeight(dp(48));
        tv.setForeground(new android.graphics.drawable.RippleDrawable(
                android.content.res.ColorStateList.valueOf(0x388AE1C4), null, pill(Color.WHITE, dp(10))));""")
    s = sub(s, "dp(36), LinearLayout.LayoutParams.MATCH_PARENT);",
            "dp(48), LinearLayout.LayoutParams.MATCH_PARENT);")

    anchor = "    private final HorizontalScrollView shortcuts;"
    s = sub(s, anchor, anchor + """
    private final HorizontalScrollView windows;
    private final TextView windowBtn;""")

    anchor = "        bar.addView(desktop);"
    s = sub(s, anchor, anchor + """
        windowBtn = keyChip("窗口", v -> {
            if (v.isSelected() || windowKeysFree()) setWindowRow(!v.isSelected());
        });
        windowBtn.setTooltipText("显示或收起窗口快捷键");
        bar.addView(windowBtn);""")

    anchor = "        rows.addView(shortcuts, editLp);"
    s = sub(s, anchor, anchor + """

        windows = new HorizontalScrollView(context);
        windows.setHorizontalScrollBarEnabled(false);
        LinearLayout actions = new LinearLayout(context);
        actions.setGravity(Gravity.CENTER_VERTICAL);
        actions.setPadding(dp(6), dp(4), dp(6), dp(4));
        actions.setBackground(pill(0xEB0A0A0C, dp(16)));
        for (SlateShortcuts action : SlateShortcuts.values()) {
            TextView button = keyChip(action.caption(), v -> {
                if (windows.isShown() && windowKeysFree()) action.send(linkSupplier.get());
            });
            button.setContentDescription(action.label);
            actions.addView(button);
        }
        windows.addView(actions);
        windows.setVisibility(GONE);
        rows.addView(windows, new LinearLayout.LayoutParams(editLp));""")

    # closeBar delegates to setKeyboardOpen(false) when the IME is open.
    for anchor in ("        barOpen = false;", "        keyboardOpen = open;", "    void releaseAllKeys() {"):
        s = sub(s, anchor, anchor + "\n        setWindowRow(false);")

    anchor = "        shortcuts.setVisibility(show ? VISIBLE : GONE);"
    s = sub(s, anchor, "        if (latched.size() != 0) setWindowRow(false);\n" + anchor)

    anchor = "    private TextView shortcut(int label, char key) {"
    return sub(s, anchor, """\
    private void setWindowRow(boolean open) {
        if (windowBtn.isSelected() == open) return;
        windowBtn.setSelected(open);
        styleChip(windowBtn, open);
        windows.animate().cancel();
        windows.setVisibility(open ? VISIBLE : GONE);
        if (open) {
            removeCallbacks(autoCloseBar);
            windows.scrollTo(0, 0);
        }
        if (open && android.animation.ValueAnimator.areAnimatorsEnabled()) {
            windows.setAlpha(0.6f);
            windows.setTranslationY(-dp(6));
            windows.animate().alpha(1f).translationY(0f).setDuration(150).start();
        } else {
            windows.setAlpha(1f);
            windows.setTranslationY(0f);
        }
    }

    private boolean windowKeysFree() {
        if (latched.size() == 0 && pressedKeys.isEmpty()) return true;
        String hint = latched.size() != 0 ? "请先取消选中的修饰键" : "请先松开键盘按键";
        Toast.makeText(getContext(), hint, Toast.LENGTH_SHORT).show();
        return false;
    }

""" + anchor)
