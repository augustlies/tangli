package com.ecut.campus;

import android.graphics.Typeface;
import android.os.Bundle;
import android.view.Gravity;
import android.view.ViewGroup;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;

/** 三级页：内置校园地图（广兰 / 抚州）或校历原图，支持双指缩放。 */
public class MapActivity extends AppCompatActivity {
    public static final String EXTRA_URL = "url";
    public static final String EXTRA_TITLE = "title";
    private static final String STATE_CAMPUS = "selected_campus";

    private boolean campusMap;
    private int selectedCampus;
    private WebView web;
    private TextView bar;
    private LinearLayout campusTabs;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        G.init(this);
        String url = getIntent().getStringExtra(EXTRA_URL);
        String title = getIntent().getStringExtra(EXTRA_TITLE);
        campusMap = url == null || url.isEmpty();
        if (campusMap && !checkCampusAccess()) return;
        selectedCampus = savedInstanceState != null
                && savedInstanceState.getInt(STATE_CAMPUS, 0) == 1 ? 1 : 0;

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(G.PAPER);

        bar = new TextView(this);
        bar.setText("‹  " + (title == null ? "图片查看" : title));
        bar.setContentDescription("返回上一页");
        bar.setTypeface(Typeface.MONOSPACE);
        bar.setTextSize(13f);
        bar.setTextColor(G.INK);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setPadding(Ui.dp(this, 16), Ui.dp(this, 12), Ui.dp(this, 16), Ui.dp(this, 12));
        bar.setMinHeight(Ui.dp(this, 48));
        bar.setOnClickListener(v -> finish());
        root.addView(bar, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        if (campusMap) {
            campusTabs = new LinearLayout(this);
            campusTabs.setPadding(Ui.dp(this, 16), 0, Ui.dp(this, 16), Ui.dp(this, 8));
            root.addView(campusTabs, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        }

        FrameLayout image = new FrameLayout(this);
        root.addView(image, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        web = new WebView(this);
        web.setBackgroundColor(G.PAPER);
        WebSettings s = web.getSettings();
        s.setBuiltInZoomControls(true);
        s.setDisplayZoomControls(false);
        s.setSupportZoom(true);
        s.setUseWideViewPort(true);
        s.setLoadWithOverviewMode(true);
        s.setAllowFileAccess(true);
        image.addView(web, Ui.match());
        if (campusMap) showCampus(selectedCampus);
        else loadImage(url);

        TextView hint = new TextView(this);
        hint.setText("双指缩放 · 拖动查看");
        hint.setTypeface(Typeface.MONOSPACE);
        hint.setTextSize(11f);
        hint.setTextColor(G.MUTE);
        hint.setGravity(Gravity.CENTER);
        FrameLayout.LayoutParams hl = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(this, 28), Gravity.BOTTOM);
        hint.setBackgroundColor(G.alpha(G.PAPER, 0xDD));
        image.addView(hint, hl);
        hint.postDelayed(() -> hint.animate().alpha(0f).setDuration(400).start(), 2500);

        setContentView(root);
        getWindow().setStatusBarColor(G.PAPER);
        getWindow().setNavigationBarColor(G.PAPER);
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (campusMap && !isFinishing()) checkCampusAccess();
    }

    private boolean checkCampusAccess() {
        if (Schools.canViewCampusMaps(this)) return true;
        Toast.makeText(this, "校园地图仅供已登录东华理工统一门户的用户查看", Toast.LENGTH_SHORT).show();
        finish();
        return false;
    }

    private void showCampus(int index) {
        selectedCampus = index;
        bar.setText("‹  校园地图 · " + (index == 1 ? "抚州校区" : "广兰校区"));
        campusTabs.removeAllViews();
        String[] labels = {"广兰校区", "抚州校区"};
        for (int i = 0; i < labels.length; i++) {
            final int campus = i;
            TextView tab = Ui.button(this, labels[i], i == index, v -> {
                if (campus != selectedCampus && checkCampusAccess()) showCampus(campus);
            });
            tab.setSelected(i == index);
            tab.setContentDescription(labels[i] + (i == index ? "，已选中" : "，切换地图"));
            tab.setMinHeight(Ui.dp(this, 48));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            if (i > 0) lp.leftMargin = Ui.dp(this, 8);
            campusTabs.addView(tab, lp);
        }
        loadImage(index == 1 ? "file:///android_asset/campus_map_fuzhou.jpg"
                : "file:///android_asset/campus_map.webp");
    }

    private void loadImage(String url) {
        String bg = String.format("#%06X", G.PAPER & 0xFFFFFF);
        String source = url.replace("&", "&amp;").replace("'", "&#39;").replace("<", "&lt;");
        String html = "<html><head><meta name='viewport' content='width=device-width,initial-scale=1,"
                + "minimum-scale=1,maximum-scale=8,user-scalable=yes'><style>html,body{margin:0;background:"
                + bg + ";}img{width:100%;height:auto;display:block;}</style></head>"
                + "<body><img src='" + source + "'></body></html>";
        web.loadDataWithBaseURL("file:///android_asset/", html, "text/html", "utf-8", null);
    }

    @Override
    protected void onSaveInstanceState(Bundle outState) {
        outState.putInt(STATE_CAMPUS, selectedCampus);
        super.onSaveInstanceState(outState);
    }

    @Override
    protected void onDestroy() {
        if (web != null) {
            web.stopLoading();
            ((ViewGroup) web.getParent()).removeView(web);
            web.destroy();
            web = null;
        }
        super.onDestroy();
    }
}
