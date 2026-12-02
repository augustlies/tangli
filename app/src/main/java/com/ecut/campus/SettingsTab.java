package com.ecut.campus;

import android.content.Intent;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AlertDialog;

import com.ecut.campus.data.Grades;
import com.ecut.campus.data.GradesStore;
import com.ecut.campus.data.SchoolProfile;
import com.ecut.campus.data.Timetable;
import com.ecut.campus.data.TimetableStore;

import java.util.Locale;

/** 「设置」页签（从 MainActivity 拆出）：一级入口、两个二级页、学校/账号状态、外观与通知。 */
final class SettingsTab {

    private final MainActivity a;
    private final View settingsFragment;

    SettingsTab(MainActivity a, View root) {
        this.a = a;
        this.settingsFragment = root;
    }

    void bind() {
        View scroll = settingsFragment.findViewById(R.id.settings_scroll);
        if (scroll != null) {
            scroll.setOnScrollChangeListener((v, sx, sy, osx, osy) -> a.refreshDockBlur());
        }
        TextView versionTv = settingsFragment.findViewById(R.id.tv_about_version);
        if (versionTv != null) {
            versionTv.setText("烫梨 · v" + BuildConfig.VERSION_NAME);
        }
        View aboutCard = settingsFragment.findViewById(R.id.card_about);
        if (aboutCard != null) aboutCard.setOnClickListener(v ->
                a.startActivity(new Intent(a, AboutActivity.class)));
        View starTv = settingsFragment.findViewById(R.id.tv_about_star);
        if (starTv != null) starTv.setOnClickListener(v -> Updater.open(a, Updater.REPO_URL));

        // ===== 0.4：一级只放入口，二级页在 fragment 内切换 =====
        View campusRow = settingsFragment.findViewById(R.id.row_settings_campus);
        if (campusRow != null) campusRow.setOnClickListener(v ->
                a.startActivity(new Intent(a, CampusActivity.class)));
        View schoolRow = settingsFragment.findViewById(R.id.row_settings_school);
        if (schoolRow != null) schoolRow.setOnClickListener(v -> a.schoolPicker.show());
        View mateRow = settingsFragment.findViewById(R.id.row_settings_classmates);
        if (mateRow != null) mateRow.setOnClickListener(v ->
                a.startActivity(new Intent(a, ClassmatesActivity.class)));
        View ttRow = settingsFragment.findViewById(R.id.row_settings_timetable_page);
        if (ttRow != null) ttRow.setOnClickListener(v -> showPage(R.id.settings_page_timetable));
        View funRow = settingsFragment.findViewById(R.id.row_settings_fun);
        if (funRow != null) funRow.setOnClickListener(v ->
                a.startActivity(new Intent(a, com.ecut.campus.fun.FunActivity.class)));
        View widgetRow = settingsFragment.findViewById(R.id.row_settings_widget_page);
        if (widgetRow != null) widgetRow.setOnClickListener(v -> showPage(R.id.settings_page_widget));
        View genRow = settingsFragment.findViewById(R.id.row_settings_general_page);
        if (genRow != null) genRow.setOnClickListener(v -> showPage(R.id.settings_page_general));
        View backTt = settingsFragment.findViewById(R.id.btn_settings_back_tt);
        if (backTt != null) backTt.setOnClickListener(v -> showPage(R.id.settings_page_root));
        View backWidget = settingsFragment.findViewById(R.id.btn_settings_back_widget);
        if (backWidget != null) backWidget.setOnClickListener(v -> showPage(R.id.settings_page_root));
        View backGen = settingsFragment.findViewById(R.id.btn_settings_back_general);
        if (backGen != null) backGen.setOnClickListener(v -> showPage(R.id.settings_page_root));
        View icsRow = settingsFragment.findViewById(R.id.row_export_ics);
        if (icsRow != null) icsRow.setOnClickListener(v -> a.exportIcs());
        bindClassRemind();
        bindNextClassNotice();
        com.google.android.material.materialswitch.MaterialSwitch rainSw =
                settingsFragment.findViewById(R.id.switch_rain_hint);
        if (rainSw != null) {
            rainSw.setChecked(Prefs.rainHint(a));
            rainSw.setOnCheckedChangeListener((b, on) -> {
                Prefs.setRainHint(a, on);
                if (on) {
                    if (!RainWeather.hasPermission(a)) {
                        RainWeather.askPermissionFromSetting(a);
                    } else {
                        RainWeather.refreshIfNeeded(a, false, a::refreshTimetableTab);
                    }
                }
                a.refreshTimetableTab();
                ClassWidget.updateAll(a.getApplicationContext());
            });
            View rainRow = settingsFragment.findViewById(R.id.row_rain_hint);
            if (rainRow != null) {
                rainRow.setOnClickListener(v -> rainSw.toggle());
            }
        }
        com.google.android.material.materialswitch.MaterialSwitch gradeSw =
                settingsFragment.findViewById(R.id.switch_grade_notify);
        if (gradeSw != null) {
            gradeSw.setChecked(Prefs.gradeNotify(a));
            gradeSw.setOnCheckedChangeListener((b, on) -> {
                Prefs.setGradeNotify(a, on);
                GradeCheckWorker.schedule(a);
                if (on) Notify.requestPermissionIfNeeded(a);
            });
        }
        renderThemeSegment();
        renderNightSegment();
        renderAppIcon();
        bindWidget();

        View gradesCard = settingsFragment.findViewById(R.id.card_settings_grades);
        if (gradesCard != null) {
            gradesCard.setOnClickListener(v ->
                    a.startActivity(new Intent(a, GradesActivity.class)));
        }

        View scheduleCard = settingsFragment.findViewById(R.id.card_settings_schedule);
        if (scheduleCard != null) {
            scheduleCard.setOnClickListener(v ->
                    a.startActivity(new Intent(a, ScheduleSettingsActivity.class)));
        }

        View timetableCard = settingsFragment.findViewById(R.id.card_settings_timetable);
        if (timetableCard != null) {
            timetableCard.setOnClickListener(v ->
                    a.startActivity(new Intent(a, TimetableSettingsActivity.class)));
        }


        View syncNowBtn = settingsFragment.findViewById(R.id.btn_settings_sync_now);
        if (syncNowBtn != null) syncNowBtn.setOnClickListener(v -> a.syncTimetable());

        View openPortalBtn = settingsFragment.findViewById(R.id.btn_settings_open_portal);
        if (openPortalBtn != null) openPortalBtn.setOnClickListener(v -> a.openWeb("portal"));

        View exportBtn = settingsFragment.findViewById(R.id.btn_export_timetable);
        if (exportBtn != null) exportBtn.setOnClickListener(v -> TimetableFiles.exportJson(a));

        View importBtn = settingsFragment.findViewById(R.id.btn_import_timetable);
        if (importBtn != null) importBtn.setOnClickListener(v -> TimetableFiles.pickImport(a));

        View excelImportBtn = settingsFragment.findViewById(R.id.btn_import_excel_timetable);
        if (excelImportBtn != null) excelImportBtn.setOnClickListener(v -> TimetableFiles.pickExcelImport(a));

        View clearDataBtn = settingsFragment.findViewById(R.id.btn_clear_local_data);
        if (clearDataBtn != null) {
            clearDataBtn.setOnClickListener(v -> new AlertDialog.Builder(a)
                    .setTitle("清空本地数据")
                    .setMessage("将清空课表、成绩与作息配置，且不可恢复。")
                    .setNegativeButton("取消", null)
                    .setPositiveButton("清空", (d, w) -> {
                        TimetableStore.clear(a);
                        GradesStore.clear(a);
                        ScheduleSettingsStore.clear(a);
                        Prefs.setLastSyncTime(a, "");
                        Prefs.setGradesDemo(a, false);
                        Prefs.setNewGradeKeys(a, java.util.Collections.emptySet());
                        Prefs.setSemesterStartDate(a, "");
                        Prefs.setCurrentWeek(a, 1);
                        androidx.core.app.NotificationManagerCompat.from(a).cancel(2001);
                        ClassWidget.updateAll(a.getApplicationContext());
                        ClassReminder.reschedule(a.getApplicationContext());
                        NextClassNotice.update(a.getApplicationContext());
                        a.refreshTimetableTab();
                        refresh();
                        Toast.makeText(a, "本地数据已清空", Toast.LENGTH_SHORT).show();
                    })
                    .show());
        }

        View resetBtn = settingsFragment.findViewById(R.id.btn_reset_targets);
        if (resetBtn != null) {
            resetBtn.setOnClickListener(v -> {
                TargetStore.resetToDefaults(a);
                Prefs.clearPortalHost(a);
                refresh();
                Toast.makeText(a, "已重置代理节点与默认路径配置", Toast.LENGTH_SHORT).show();
            });
        }

        View editBtn = settingsFragment.findViewById(R.id.btn_edit_targets);
        if (editBtn != null) {
            editBtn.setOnClickListener(v ->
                    a.startActivity(new Intent(a, TargetEditActivity.class)));
        }
    }

    private int settingsPage = R.id.settings_page_root;

    void showPage(int pageId) {
        showPage(pageId, true);
    }

    void showPage(int pageId, boolean animate) {
        int[] pages = {R.id.settings_page_root, R.id.settings_page_timetable, R.id.settings_page_widget, R.id.settings_page_general};
        boolean forward = pageId != R.id.settings_page_root;
        for (int id : pages) {
            View p = settingsFragment.findViewById(id);
            if (p == null) continue;
            p.animate().cancel();
            if (id == pageId) {
                p.setVisibility(View.VISIBLE);
                if (animate) {
                    p.setAlpha(0f);
                    p.setTranslationX((forward ? 1 : -1) * 36 * a.getResources().getDisplayMetrics().density);
                    p.animate().alpha(1f).translationX(0f).setDuration(220)
                            .setInterpolator(new android.view.animation.DecelerateInterpolator(1.6f)).start();
                } else {
                    p.setAlpha(1f);
                    p.setTranslationX(0f);
                }
            } else {
                p.setVisibility(View.GONE);
            }
        }
        settingsPage = pageId;
        if (pageId == R.id.settings_page_widget) { renderWidgetBg(); renderWidgetExamSettings(); }
        View scroll = settingsFragment.findViewById(R.id.settings_scroll);
        if (scroll != null) {
            scroll.scrollTo(0, 0);
            scroll.post(a::refreshDockBlur);
        }
        a.refreshDockBlur();
    }

    /** 主题两段：纸墨 / 磨砂玻璃。切换时从点的位置圆形扩散。 */
    private void renderThemeSegment() {
        renderSegment(R.id.seg_theme, new String[]{"纸墨", "磨砂玻璃"}, Prefs.theme(a), (v, theme) -> {
            if (theme == Prefs.theme(a)) return;
            v.performHapticFeedback(android.view.HapticFeedbackConstants.VIRTUAL_KEY);
            ThemeReveal.capture(a, v, a.currentTab, settingsPage);
            Prefs.setTheme(a, theme);
            a.recreate();
        });
    }

    /** 深色模式三段：跟随系统 / 浅色 / 深色。 */
    private void renderNightSegment() {
        renderSegment(R.id.seg_night_mode, new String[]{"跟随系统", "浅色", "深色"}, Prefs.nightMode(a), (v, mode) -> {
            if (mode == Prefs.nightMode(a)) return;
            ThemeReveal.capture(a, v, a.currentTab, settingsPage);
            Prefs.setNightMode(a, mode);
            ClassWidget.updateAll(a.getApplicationContext()); // 桌面小组件跟着换深浅色
            App.applyNightMode(mode); // 会重建 Activity
        });
    }

    private interface SegmentPick { void pick(View v, int index); }

    /** 分段选择器：外框（纸墨发丝描边 / 玻璃浅底）+ 选中段墨色实底。主题、深色模式共用。 */
    private void renderSegment(int segId, String[] labels, int cur, SegmentPick onPick) {
        LinearLayout seg = settingsFragment.findViewById(segId);
        if (seg == null) return;
        seg.removeAllViews();
        float d = a.getResources().getDisplayMetrics().density;
        GradientDrawable box = new GradientDrawable();
        box.setCornerRadius((G.GLASS ? 19 : 6) * d);
        if (G.GLASS) box.setColor(G.CHIP); else box.setStroke(Math.max(1, Math.round(d)), G.STROKE);
        seg.setBackground(box);
        seg.setPadding(Math.round(3 * d), Math.round(3 * d), Math.round(3 * d), Math.round(3 * d));
        for (int i = 0; i < labels.length; i++) {
            final int index = i;
            TextView tv = new TextView(a);
            tv.setText(labels[i]);
            tv.setGravity(android.view.Gravity.CENTER);
            tv.setTextSize(12.5f);
            boolean on = i == cur;
            tv.setTypeface(on ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT);
            tv.setTextColor(on ? G.ON_INK : G.SUB);
            if (on) {
                GradientDrawable bg = new GradientDrawable();
                bg.setCornerRadius((G.GLASS ? 16 : 4) * d);
                bg.setColor(G.INK);
                tv.setBackground(bg);
            }
            tv.setOnClickListener(v -> onPick.pick(v, index));
            seg.addView(tv, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f));
        }
    }

    /** 返回键：在二级页时先回一级页，返回 true 表示已处理。 */
    boolean backToRoot() {
        if (settingsPage == R.id.settings_page_root) return false;
        showPage(R.id.settings_page_root);
        return true;
    }

    void refresh() {
        if (settingsFragment == null) return;
        TextView gradeSummary = settingsFragment.findViewById(R.id.tv_settings_grade_summary);
        if (gradeSummary != null) {
            Grades grades = GradesStore.load(a);
            if (grades.totalCourseCount() == 0) {
                gradeSummary.setText("尚未同步成绩");
            } else {
                gradeSummary.setText(String.format(Locale.US, "GPA %.2f  ·  加权 %.1f%s",
                        grades.summary.gpa, grades.summary.weightedScore,
                        Prefs.isGradesDemo(a) ? "  ·  演示数据" : ""));
            }
        }

        TextView statusLine = settingsFragment.findViewById(R.id.tv_settings_status_line);
        if (statusLine != null) {
            statusLine.setText(Schools.isEcut(a)
                    ? com.ecut.campus.data.AcademicCalendar.statusLine(WeekMath.todayDateLabel())
                    : Schools.current(a).name);
        }
        TextView gradeNew = settingsFragment.findViewById(R.id.tv_settings_grade_new);
        if (gradeNew != null) {
            int n = Prefs.newGradeKeys(a).size();
            if (n > 0) {
                gradeNew.setText("● " + n + " 门新成绩");
                gradeNew.setTextSize(11f);
                gradeNew.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
                gradeNew.setTextColor(G.ACCENT);
            } else {
                gradeNew.setText("›");
                gradeNew.setTextSize(22f);
                gradeNew.setTypeface(Typeface.DEFAULT);
                gradeNew.setTextColor(G.MUTE);
            }
        }

        TextView scheduleSummary = settingsFragment.findViewById(R.id.tv_settings_schedule_summary);
        if (scheduleSummary != null) {
            ScheduleSettings s = ScheduleSettingsStore.load(a);
            int n = s.sectionCount();
            scheduleSummary.setText("每天 " + n + " 节  ·  第 1 节 " + s.firstClassStart + " 开始  ·  第 " + n + " 节 "
                    + s.rangeLabel(n));
        }

        TextView timetableSummary = settingsFragment.findViewById(R.id.tv_settings_timetable_summary);
        if (timetableSummary != null) {
            String start = Prefs.semesterStartDate(a);
            timetableSummary.setText((Prefs.displayDays(a) == 5 ? "五天模式" : "七天模式")
                    + (start.isEmpty() ? "  ·  未设开学日期" : ""));
        }
        com.google.android.material.materialswitch.MaterialSwitch rainSw =
                settingsFragment.findViewById(R.id.switch_rain_hint);
        if (rainSw != null && rainSw.isChecked() != Prefs.rainHint(a)) {
            rainSw.setChecked(Prefs.rainHint(a));
        }

        SchoolProfile school = Schools.current(a);
        bindSchoolRow(school);
        TextView hostTv = settingsFragment.findViewById(R.id.host_status_text);
        TextView badgeTv = settingsFragment.findViewById(R.id.tv_settings_node_badge);
        String host = Prefs.portalHost(a);
        boolean hasSession = Prefs.hasPortalSession(a);
        if (hostTv != null && !school.isEcut()) {
            bindOtherSchoolAccount(school, hostTv, badgeTv, hasSession);
        } else if (hostTv != null) {
            if (hasSession) {
                hostTv.setText(host != null && !host.isEmpty()
                        ? "统一门户已登录 · 教务节点 " + host
                        : "统一门户已登录 · 课表与成绩可静默更新");
                if (badgeTv != null) {
                    badgeTv.setText("● 已登录");
                    badgeTv.setTextColor(G.INK);
                    badgeTv.setBackgroundColor(0x00000000);
                }
                if (Prefs.sessionExpired(a)) {
                    hostTv.setText("登录已过期：点「登录统一门户」重新登录一次，课表和成绩才能继续更新");
                    if (badgeTv != null) {
                        badgeTv.setText("● 登录已过期");
                        badgeTv.setTextColor(G.ACCENT);
                    }
                }
            } else {
                hostTv.setText("首次使用请点击「登录统一门户」；登录一次后课表与成绩可静默更新");
                if (badgeTv != null) {
                    badgeTv.setText("○ 待连接");
                    badgeTv.setTextColor(G.MUTE);
                    badgeTv.setBackgroundColor(0x00000000);
                }
            }
        }

        TextView summaryTv = settingsFragment.findViewById(R.id.tv_settings_data_summary);
        if (summaryTv != null) {
            Timetable t = TimetableStore.load(a);
            Grades g = GradesStore.load(a);
            String sync = Prefs.lastSyncTime(a);
            summaryTv.setText("本地课表：" + t.courses.size() + " 门  ·  本地成绩："
                    + g.totalCourseCount() + " 门"
                    + (sync.isEmpty() ? "" : ("  ·  更新于 " + sync)));
        }
    }

    // ==================== 学校 ====================

    /** 设置页「学校」行与东华理工专属入口的显隐。 */
    /** 「00」位置：有缓存的校徽就显示原色校徽，没有就后台去学校官网抓一次。 */
    private void bindSchoolBadge(SchoolProfile school) {
        if (settingsFragment == null) return;
        android.widget.ImageView badge = settingsFragment.findViewById(R.id.iv_settings_school_badge);
        TextView index = settingsFragment.findViewById(R.id.tv_settings_school_index);
        if (badge == null || index == null) return;
        android.graphics.Bitmap bmp = SchoolBadgeLoader.cached(a, school);
        if (bmp != null) {
            badge.setImageBitmap(bmp);
            badge.setVisibility(View.VISIBLE);
            index.setVisibility(View.INVISIBLE);
            return;
        }
        badge.setVisibility(View.GONE);
        index.setVisibility(View.VISIBLE);
        final String schoolId = school.id;
        SchoolBadgeLoader.ensure(a, school, b -> {
            if (a.isFinishing() || a.isDestroyed() || settingsFragment == null) return;
            if (!schoolId.equals(Schools.current(a).id)) return;
            if (badge == null || index == null) return;
            badge.setImageBitmap(b);
            badge.setAlpha(0f);
            badge.setVisibility(View.VISIBLE);
            badge.animate().alpha(1f).setDuration(220).start();
            index.setVisibility(View.INVISIBLE);
        });
    }

    private void bindSchoolRow(SchoolProfile school) {
        bindSchoolBadge(school);
        TextView sub = settingsFragment.findViewById(R.id.tv_settings_school_sub);
        if (sub != null) {
            String detail = school.isEcut() ? "已适配 · 课表、成绩、校历、地图"
                    : (school.vendor == SchoolProfile.Vendor.OTHER
                        && school.loginUrl != null && school.loginUrl.contains("wdkb")
                        ? "金智" : school.vendor.label) + "教务"
                    + (school.supportsBackgroundSync() ? " · 可后台同步课表" : " · 在教务页「导入此页课表」")
                    + (school.supportsGrades() ? " · 成绩" : "");
            sub.setText(school.name + " · " + detail);
        }
        int vis = school.ecutFeatures ? View.VISIBLE : View.GONE;
        View campusRow = settingsFragment.findViewById(R.id.row_settings_campus);
        if (campusRow != null) campusRow.setVisibility(vis);
        View campusHair = settingsFragment.findViewById(R.id.hair_settings_campus);
        if (campusHair != null) campusHair.setVisibility(vis);
        TextView portalBtn = settingsFragment.findViewById(R.id.btn_settings_open_portal);
        if (portalBtn != null) portalBtn.setText("登录" + Schools.loginLabel(a));
        TextView gradeSummary = settingsFragment.findViewById(R.id.tv_settings_grade_summary);
        if (gradeSummary != null && !school.supportsGrades()) gradeSummary.setText("这个学校暂不支持成绩");
    }

    private void bindOtherSchoolAccount(SchoolProfile school, TextView hostTv, TextView badgeTv,
                                        boolean hasSession) {
        String how = school.supportsBackgroundSync()
                ? "课表可在后台同步" : "登录后在课表页点「导入此页课表」";
        if (hasSession && Prefs.sessionExpired(a)) {
            hostTv.setText("登录已过期：点「登录教务系统」重新登录一次");
            if (badgeTv != null) {
                badgeTv.setText("● 登录已过期");
                badgeTv.setTextColor(G.ACCENT);
            }
        } else if (hasSession) {
            hostTv.setText("教务系统已登录 · " + how);
            if (badgeTv != null) {
                badgeTv.setText("● 已登录");
                badgeTv.setTextColor(G.INK);
                badgeTv.setBackgroundColor(0x00000000);
            }
        } else {
            hostTv.setText("首次使用请点「登录教务系统」，在网页里登录你的教务账号；" + how);
            if (badgeTv != null) {
                badgeTv.setText("○ 待连接");
                badgeTv.setTextColor(G.MUTE);
                badgeTv.setBackgroundColor(0x00000000);
            }
        }
    }

    private static final int[] REMIND_LEADS = {5, 10, 15, 20};

    // ===== 桌面组件：一键添加 + 自选背景 =====
    private void bindWidget() {
        View pin = settingsFragment.findViewById(R.id.row_widget_pin);
        if (pin != null) pin.setOnClickListener(v -> PinWidgetActivity.choose(a));
        View allow = settingsFragment.findViewById(R.id.row_widget_bg_allow);
        if (allow != null) allow.setOnClickListener(v -> BgAllow.show(a));
        View reset = settingsFragment.findViewById(R.id.btn_widget_bg_reset);
        if (reset != null) reset.setOnClickListener(v -> {
            WidgetBg.clear(a, true);
            ClassWidget.updateAll(a.getApplicationContext());
            renderWidgetBg();
            Toast.makeText(a, "组件背景已恢复默认", Toast.LENGTH_SHORT).show();
        });
        android.widget.SeekBar seek = settingsFragment.findViewById(R.id.seek_widget_mask);
        if (seek != null) {
            seek.setProgress(Prefs.widgetMask(a));
            seek.setOnSeekBarChangeListener(new android.widget.SeekBar.OnSeekBarChangeListener() {
                @Override public void onProgressChanged(android.widget.SeekBar b, int p, boolean user) {
                    TextView tv = settingsFragment.findViewById(R.id.tv_widget_mask);
                    if (tv != null) tv.setText(p + "%");
                }
                @Override public void onStartTrackingTouch(android.widget.SeekBar b) {}
                @Override public void onStopTrackingTouch(android.widget.SeekBar b) {
                    Prefs.setWidgetMask(a, b.getProgress());
                    ClassWidget.updateAll(a.getApplicationContext()); // 松手就刷新桌面上的小组件
                    renderWidgetBg();
                }
            });
        }
        bindWidgetExamSettings();
        renderWidgetBg();
        renderWidgetExamSettings();
    }

    private void bindWidgetExamSettings() {
        com.google.android.material.materialswitch.MaterialSwitch sw =
                settingsFragment.findViewById(R.id.switch_widget_exam_enabled);
        View rowEnable = settingsFragment.findViewById(R.id.row_widget_exam_enabled);
        if (sw != null) {
            sw.setOnCheckedChangeListener(null);
            sw.setChecked(Prefs.widgetExamEnabled(a));
            sw.setOnCheckedChangeListener((b, on) -> {
                Prefs.setWidgetExamEnabled(a, on);
                ClassWidget.updateAll(a.getApplicationContext());
                renderWidgetExamSettings();
            });
            if (rowEnable != null) rowEnable.setOnClickListener(v -> sw.toggle());
        }
        View filterRow = settingsFragment.findViewById(R.id.row_widget_exam_filter);
        if (filterRow != null) filterRow.setOnClickListener(v -> showExamFilterDialog());
        View leadRow = settingsFragment.findViewById(R.id.row_widget_exam_lead);
        if (leadRow != null) leadRow.setOnClickListener(v -> showExamLeadDialog());
        View intervalRow = settingsFragment.findViewById(R.id.row_widget_exam_interval);
        if (intervalRow != null) intervalRow.setOnClickListener(v -> showExamIntervalDialog());
    }

    private void renderWidgetExamSettings() {
        boolean on = Prefs.widgetExamEnabled(a);
        com.google.android.material.materialswitch.MaterialSwitch sw =
                settingsFragment.findViewById(R.id.switch_widget_exam_enabled);
        if (sw != null && sw.isChecked() != on) sw.setChecked(on);
        TextView enabledSub = settingsFragment.findViewById(R.id.tv_widget_exam_enabled_sub);
        if (enabledSub != null) {
            enabledSub.setText(on ? "在小组件底栏提示近期考试与测验" : "已关闭，不占用小组件底部空间");
        }
        View filterRow = settingsFragment.findViewById(R.id.row_widget_exam_filter);
        View leadRow = settingsFragment.findViewById(R.id.row_widget_exam_lead);
        View intervalRow = settingsFragment.findViewById(R.id.row_widget_exam_interval);
        for (View row : new View[]{filterRow, leadRow, intervalRow}) {
            if (row == null) continue;
            row.setEnabled(on);
            row.setAlpha(on ? 1f : 0.45f);
        }

        ClassPlans.Ctx plans = ClassPlans.load(a);
        String today = ClassPlans.ymd(System.currentTimeMillis());
        java.util.List<com.ecut.campus.data.ExamCountdown.Event> candidates =
                ExamCountdownStore.allCandidates(a, plans.t, plans.start, plans.totalWeeks, today);
        java.util.Set<String> hidden = ExamCountdownStore.hiddenIds(a);
        int selectedCount = 0;
        for (com.ecut.campus.data.ExamCountdown.Event e : candidates) {
            if (!hidden.contains(e.id)) selectedCount++;
        }
        TextView filterSub = settingsFragment.findViewById(R.id.tv_widget_exam_filter_sub);
        if (filterSub != null) {
            if (candidates.isEmpty()) {
                filterSub.setText("当前课表暂无考试，长按课表卡片可手动添加");
            } else if (selectedCount == candidates.size()) {
                filterSub.setText("全部已检测考试（共 " + candidates.size() + " 场）");
            } else if (selectedCount == 0) {
                filterSub.setText("已全部取消勾选，小组件不显示考试");
            } else {
                filterSub.setText("已选 " + selectedCount + " / " + candidates.size() + " 场");
            }
        }

        int leadDays = Prefs.widgetExamLeadDays(a);
        TextView leadSub = settingsFragment.findViewById(R.id.tv_widget_exam_lead_sub);
        if (leadSub != null) {
            leadSub.setText(leadDays == 0 ? "不限天数（有考试就显示）" : "考前 " + leadDays + " 天内才显示");
        }

        int flipSec = Prefs.widgetExamFlipSeconds(a);
        TextView intervalSub = settingsFragment.findViewById(R.id.tv_widget_exam_interval_sub);
        if (intervalSub != null) {
            intervalSub.setText(flipSec == 0 ? "不自动切换（只看最近一场）" : "每 " + flipSec + " 秒切换一次");
        }

        TextView entrySub = settingsFragment.findViewById(R.id.tv_settings_widget_page_sub);
        if (entrySub != null) {
            int placed = ClassWidget.placedCount(a);
            String prefix = placed > 0 ? "已放 " + placed + " 个，" : "";
            String tail = on ? (leadDays == 0 ? "考试倒计时开启" : "考前 " + leadDays + " 天提醒") : "考试倒计时已关";
            entrySub.setText(prefix + tail);
        }
    }

    private void showExamFilterDialog() {
        ClassPlans.Ctx plans = ClassPlans.load(a);
        String today = ClassPlans.ymd(System.currentTimeMillis());
        java.util.List<com.ecut.campus.data.ExamCountdown.Event> candidates =
                ExamCountdownStore.allCandidates(a, plans.t, plans.start, plans.totalWeeks, today);
        if (candidates.isEmpty()) {
            new AlertDialog.Builder(a)
                    .setTitle("显示的考试")
                    .setMessage("当前课表没有检测到四六级、计算机二级、考研、国考、普通话或期末等考试，长按课表上的任意课程卡片也能手动设置。")
                    .setPositiveButton("知道了", null)
                    .show();
            return;
        }
        java.util.Set<String> hidden = ExamCountdownStore.hiddenIds(a);
        String[] labels = new String[candidates.size()];
        boolean[] checked = new boolean[candidates.size()];
        for (int i = 0; i < candidates.size(); i++) {
            com.ecut.campus.data.ExamCountdown.Event e = candidates.get(i);
            int days = Math.max(0, com.ecut.campus.data.ExamCountdown.remainingDays(today, e.date));
            labels[i] = e.name + "（" + (days == 0 ? "今天" : days + "天后") + "）";
            checked[i] = !hidden.contains(e.id);
        }
        AlertDialog dlg = new AlertDialog.Builder(a)
                .setTitle("显示的考试")
                .setMultiChoiceItems(labels, checked, (d, which, isChecked) -> checked[which] = isChecked)
                .setNeutralButton("全选", null)
                .setNegativeButton("取消", null)
                .setPositiveButton("确定", (d, w) -> {
                    java.util.Set<String> nextHidden = new java.util.HashSet<>(hidden);
                    for (int i = 0; i < candidates.size(); i++) {
                        String id = candidates.get(i).id;
                        if (checked[i]) nextHidden.remove(id);
                        else nextHidden.add(id);
                    }
                    ExamCountdownStore.setHiddenIds(a, nextHidden);
                    ClassWidget.updateAll(a.getApplicationContext());
                    renderWidgetExamSettings();
                })
                .create();
        dlg.setOnShowListener(x -> dlg.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener(btn -> {
            android.widget.ListView lv = dlg.getListView();
            for (int i = 0; i < checked.length; i++) {
                checked[i] = true;
                if (lv != null) lv.setItemChecked(i, true);
            }
        }));
        dlg.show();
    }

    private void showExamLeadDialog() {
        final int[] values = {0, 7, 14, 30, 60, -1};
        String[] labels = {"不限天数（有考试就显示）", "考前 7 天内", "考前 14 天内", "考前 30 天内", "考前 60 天内", "自定义天数…"};
        int cur = Prefs.widgetExamLeadDays(a);
        int checked = 5;
        for (int i = 0; i < values.length - 1; i++) {
            if (values[i] == cur) { checked = i; break; }
        }
        new AlertDialog.Builder(a)
                .setTitle("提前几天开始提醒")
                .setSingleChoiceItems(labels, checked, (dlg, which) -> {
                    dlg.dismiss();
                    if (values[which] < 0) {
                        showCustomLeadDaysDialog();
                        return;
                    }
                    Prefs.setWidgetExamLeadDays(a, values[which]);
                    ClassWidget.updateAll(a.getApplicationContext());
                    renderWidgetExamSettings();
                })
                .setNegativeButton("取消", null)
                .show();
    }

    private void showCustomLeadDaysDialog() {
        float d = a.getResources().getDisplayMetrics().density;
        LinearLayout wrap = new LinearLayout(a);
        wrap.setOrientation(LinearLayout.VERTICAL);
        wrap.setPadding(Math.round(20 * d), Math.round(12 * d), Math.round(20 * d), 0);
        android.widget.EditText input = new android.widget.EditText(a);
        input.setInputType(android.text.InputType.TYPE_CLASS_NUMBER);
        input.setSingleLine(true);
        input.setHint("输入 1~365 的天数，例如 21");
        input.setHintTextColor(G.MUTE);
        input.setTextColor(G.INK);
        input.setTextSize(15f);
        input.setBackgroundResource(R.drawable.bg_gauge_input);
        int pf = Math.round(10 * d);
        input.setPadding(0, pf, 0, pf);
        int cur = Prefs.widgetExamLeadDays(a);
        if (cur > 0) {
            input.setText(Integer.toString(cur));
            input.setSelection(input.getText().length());
        }
        wrap.addView(input);
        new AlertDialog.Builder(a)
                .setTitle("自定义提醒天数")
                .setView(wrap)
                .setNegativeButton("取消", null)
                .setPositiveButton("确定", (dlg, w) -> {
                    int val;
                    try {
                        val = Integer.parseInt(input.getText().toString().trim());
                    } catch (Exception e) {
                        Toast.makeText(a, "请输入 1 到 365 之间的整数", Toast.LENGTH_SHORT).show();
                        return;
                    }
                    if (val < 1 || val > 365) {
                        Toast.makeText(a, "请输入 1 到 365 之间的整数", Toast.LENGTH_SHORT).show();
                        return;
                    }
                    Prefs.setWidgetExamLeadDays(a, val);
                    ClassWidget.updateAll(a.getApplicationContext());
                    renderWidgetExamSettings();
                })
                .show();
    }

    private void showExamIntervalDialog() {
        final int[] values = {3, 6, 10, 15, 0};
        String[] labels = {"每 3 秒", "每 6 秒（默认）", "每 10 秒", "每 15 秒", "不自动切换"};
        int cur = Prefs.widgetExamFlipSeconds(a);
        int checked = 1;
        for (int i = 0; i < values.length; i++) {
            if (values[i] == cur) { checked = i; break; }
        }
        new AlertDialog.Builder(a)
                .setTitle("多场考试切换间隔")
                .setSingleChoiceItems(labels, checked, (dlg, which) -> {
                    Prefs.setWidgetExamFlipSeconds(a, values[which]);
                    ClassWidget.updateAll(a.getApplicationContext());
                    renderWidgetExamSettings();
                    dlg.dismiss();
                })
                .setNegativeButton("取消", null)
                .show();
    }

    /** 组件背景一栏：分段（默认 / 选一张图片）、遮罩滑杆、按图亮度给的提示。 */
    void renderWidgetBg() {
        boolean img = WidgetBg.active(a);
        int mask = Prefs.widgetMask(a);
        renderSegment(R.id.seg_widget_bg, new String[]{"默认", "选一张图片"}, img ? 1 : 0, (v, i) -> {
            if (i == 1) {
                WidgetBg.pick(a); // 已经有图时再点也能换一张
            } else if (WidgetBg.active(a)) {
                WidgetBg.clear(a, false);
                ClassWidget.updateAll(a.getApplicationContext());
                renderWidgetBg();
            }
        });
        View box = settingsFragment.findViewById(R.id.box_widget_mask);
        if (box != null) box.setVisibility(img ? View.VISIBLE : View.GONE);
        android.widget.SeekBar seek = settingsFragment.findViewById(R.id.seek_widget_mask);
        if (seek != null && seek.getProgress() != mask) seek.setProgress(mask);
        TextView mtv = settingsFragment.findViewById(R.id.tv_widget_mask);
        if (mtv != null) mtv.setText(mask + "%");
        TextView sub = settingsFragment.findViewById(R.id.tv_widget_bg_sub);
        if (sub != null) sub.setText(img ? "自选图片 · 遮罩 " + mask + "%" : "默认纸色，跟着浅色 / 深色走");
        TextView hint = settingsFragment.findViewById(R.id.tv_widget_bg_hint);
        if (hint != null && img) {
            double g = WidgetBg.headerGray(a);
            boolean night = (a.getResources().getConfiguration().uiMode
                    & android.content.res.Configuration.UI_MODE_NIGHT_MASK)
                    == android.content.res.Configuration.UI_MODE_NIGHT_YES;
            double mg = com.ecut.campus.data.WidgetLook.gray(WidgetBg.maskColor(night));
            int want = g < 0 ? mask : com.ecut.campus.data.WidgetLook.suggestedMask(g, mg, mask);
            hint.setText(want > mask
                    ? "这张图标题那块明暗混杂，遮罩调到 " + want + "% 左右字会更清楚"
                    : "遮罩越高，字越清楚；字的深浅会跟着图自动换");
        }
        TextView pinSub = settingsFragment.findViewById(R.id.tv_widget_pin_sub);
        if (pinSub != null) {
            int n = ClassWidget.placedCount(a);
            pinSub.setText(n > 0 ? "已放了 " + n + " 个 · 今日课程，4×2 或拉成 2×2"
                    : "今日课程，4×2 或拉成 2×2，放到桌面一眼就知道");
        }
        TextView allowSub = settingsFragment.findViewById(R.id.tv_widget_bg_allow_sub);
        if (allowSub != null) allowSub.setText(BgAllow.status(a));
        renderWidgetExamSettings();
    }

    /** 选完图片回来：后台复制缩小，好了刷新小组件和这一栏。 */
    void onWidgetImagePicked(android.net.Uri uri) {
        Toast.makeText(a, "正在处理图片…", Toast.LENGTH_SHORT).show();
        android.content.Context app = a.getApplicationContext();
        new Thread(() -> {
            boolean ok = WidgetBg.importFrom(app, uri);
            if (ok) ClassWidget.updateAll(app);
            a.runOnUiThread(() -> {
                if (a.isFinishing()) return;
                renderWidgetBg();
                Toast.makeText(a, ok ? "组件背景换好了" : "这张图读不了，换一张试试", Toast.LENGTH_SHORT).show();
            });
        }, "widget-bg").start();
    }

    private void bindClassRemind() {
        com.google.android.material.materialswitch.MaterialSwitch sw =
                settingsFragment.findViewById(R.id.switch_class_remind);
        TextView sub = settingsFragment.findViewById(R.id.tv_class_remind_sub);
        View row = settingsFragment.findViewById(R.id.row_class_remind);
        if (sw == null) return;
        Runnable label = () -> {
            if (sub == null) return;
            String t = "提前 " + Prefs.classRemindLead(a) + " 分钟通知课程和教室";
            if (Prefs.classRemind(a) && !ClassReminder.canNotify(a)) t += " · 通知被关了，收不到";
            else if (Prefs.classRemind(a)) t += " · 点这里改时间";
            sub.setText(t);
        };
        sw.setOnCheckedChangeListener(null);
        sw.setChecked(Prefs.classRemind(a));
        label.run();
        sw.setOnCheckedChangeListener((b, on) -> {
            Prefs.setClassRemind(a, on);
            if (on) Notify.requestPermissionIfNeeded(a);
            ClassReminder.reschedule(a);
            label.run();
        });
        if (row != null) row.setOnClickListener(v -> {
            if (!Prefs.classRemind(a)) { sw.setChecked(true); return; }
            String[] items = new String[REMIND_LEADS.length];
            int checked = 1;
            for (int i = 0; i < REMIND_LEADS.length; i++) {
                items[i] = "提前 " + REMIND_LEADS[i] + " 分钟";
                if (REMIND_LEADS[i] == Prefs.classRemindLead(a)) checked = i;
            }
            new AlertDialog.Builder(a).setTitle("上课前多久提醒")
                    .setSingleChoiceItems(items, checked, (d, w) -> {
                        Prefs.setClassRemindLead(a, REMIND_LEADS[w]);
                        ClassReminder.reschedule(a);
                        label.run();
                        d.dismiss();
                    })
                    .setNegativeButton("取消", null)
                    .show();
        });
    }
    // ===== 1.2.7：通知栏常驻「下一节课」（默认关） =====
    private void bindNextClassNotice() {
        com.google.android.material.materialswitch.MaterialSwitch sw =
                settingsFragment.findViewById(R.id.switch_next_class_notice);
        TextView sub = settingsFragment.findViewById(R.id.tv_next_class_notice_sub);
        View row = settingsFragment.findViewById(R.id.row_next_class_notice);
        if (sw == null) return;
        sw.setOnCheckedChangeListener(null);
        sw.setChecked(Prefs.nextClassNotice(a));
        renderNextClassNoticeSub(sub);
        sw.setOnCheckedChangeListener((b, on) -> {
            Prefs.setNextClassNotice(a, on);
            if (on) Notify.requestPermissionIfNeeded(a);
            NextClassNotice.update(a.getApplicationContext());
            renderNextClassNoticeSub(sub);
        });
        if (row != null) row.setOnClickListener(v -> sw.toggle());
    }

    private void renderNextClassNoticeSub(TextView sub) {
        if (sub == null) return;
        String t = "一条静音的常驻通知：课名、时间、教室";
        if (Prefs.nextClassNotice(a) && !ClassReminder.canNotify(a)) t += " · 通知被关了，显示不出来";
        else if (Prefs.nextClassNotice(a)) t += " · 今天上完显示明天第一节";
        sub.setText(t);
    }

    // ===== 1.2.7：应用图标（刻度梨 / 大肥鱼，彩蛋：本本） =====
    /** 两个并排的小卡片：图标预览 + 名字，选中的描墨色边。 */
    void renderAppIcon() {
        LinearLayout box = settingsFragment.findViewById(R.id.box_app_icon);
        if (box == null) return;
        box.removeAllViews();
        float d = a.getResources().getDisplayMetrics().density;
        com.ecut.campus.data.AppIconOption cur = AppIcon.current(a);
        boolean unlocked = Prefs.benbenUnlocked(a) || cur == com.ecut.campus.data.AppIconOption.BENBEN;
        com.ecut.campus.data.AppIconOption[] opts = com.ecut.campus.data.AppIconOption.visible(unlocked);
        for (int i = 0; i < opts.length; i++) {
            com.ecut.campus.data.AppIconOption o = opts[i];
            boolean on = o == cur;
            LinearLayout cell = new LinearLayout(a);
            cell.setOrientation(LinearLayout.HORIZONTAL);
            cell.setGravity(android.view.Gravity.CENTER_VERTICAL);
            int pad = Math.round(10 * d);
            cell.setPadding(pad, pad, pad, pad);
            GradientDrawable bg = new GradientDrawable();
            bg.setCornerRadius((G.GLASS ? 16 : 6) * d);
            if (G.GLASS) bg.setColor(G.CHIP);
            bg.setStroke(Math.max(1, Math.round((on ? 2 : 1) * d)), on ? G.INK : G.STROKE);
            cell.setBackground(bg);
            cell.setContentDescription("应用图标：" + o.label + (on ? "，已选" : ""));

            android.widget.ImageView iv = new android.widget.ImageView(a);
            iv.setImageDrawable(iconPreview(o));
            iv.setScaleType(android.widget.ImageView.ScaleType.FIT_CENTER);
            int sz = Math.round(40 * d);
            cell.addView(iv, new LinearLayout.LayoutParams(sz, sz));

            TextView tv = new TextView(a);
            tv.setText(o == com.ecut.campus.data.AppIconOption.DEFAULT ? o.label + "\n默认" : o.label);
            tv.setTextSize(13f);
            tv.setTypeface(on ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT);
            tv.setTextColor(on ? G.INK : G.SUB);
            LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            tlp.setMarginStart(Math.round(10 * d));
            cell.addView(tv, tlp);

            cell.setOnClickListener(v -> {
                if (o == AppIcon.current(a)) {
                    // 彩蛋：连点当前选中的卡片解锁「本本」
                    if (unlocked) return;
                    long now = android.os.SystemClock.uptimeMillis();
                    if (now - lastIconTap > 1500) iconTaps = 0;
                    lastIconTap = now;
                    if (++iconTaps >= com.ecut.campus.data.AppIconOption.UNLOCK_TAPS) {
                        iconTaps = 0;
                        Prefs.setBenbenUnlocked(a);
                        v.performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS);
                        renderAppIcon();
                        Toast.makeText(a, "你发现了本本 ✦", Toast.LENGTH_LONG).show();
                    }
                    return;
                }
                v.performHapticFeedback(android.view.HapticFeedbackConstants.VIRTUAL_KEY);
                AppIcon.apply(a.getApplicationContext(), o);
                renderAppIcon();
                Toast.makeText(a, "图标换成「" + o.label + "」了，桌面可能要等几秒才变", Toast.LENGTH_LONG).show();
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            if (i > 0) lp.setMarginStart(Math.round(10 * d));
            box.addView(cell, lp);
        }
    }

    /** 图标预览：8.0+ 是自适应图标，放大 1.5 倍只露中间那块（和桌面裁出来的差不多），再裁圆角。 */
    private android.graphics.drawable.Drawable iconPreview(com.ecut.campus.data.AppIconOption o) {
        int res = o == com.ecut.campus.data.AppIconOption.ART ? R.mipmap.ic_launcher_art
                : o == com.ecut.campus.data.AppIconOption.BENBEN ? R.mipmap.ic_launcher_benben : R.mipmap.ic_launcher;
        android.graphics.drawable.Drawable dr = androidx.core.content.ContextCompat.getDrawable(a, res);
        if (dr == null) return null;
        if (android.os.Build.VERSION.SDK_INT >= 26 && dr instanceof android.graphics.drawable.AdaptiveIconDrawable) {
            android.graphics.drawable.AdaptiveIconDrawable ad = (android.graphics.drawable.AdaptiveIconDrawable) dr;
            int px = Math.round(40 * a.getResources().getDisplayMetrics().density);
            android.graphics.Bitmap bmp = android.graphics.Bitmap.createBitmap(px, px, android.graphics.Bitmap.Config.ARGB_8888);
            android.graphics.Canvas cv = new android.graphics.Canvas(bmp);
            android.graphics.Path clip = new android.graphics.Path();
            float r = px * 0.24f;
            clip.addRoundRect(0, 0, px, px, r, r, android.graphics.Path.Direction.CW);
            cv.clipPath(clip);
            int ext = Math.round(px * 0.25f);
            android.graphics.drawable.Drawable[] layers = {ad.getBackground(), ad.getForeground()};
            for (android.graphics.drawable.Drawable l : layers) {
                if (l == null) continue;
                l.setBounds(-ext, -ext, px + ext, px + ext);
                l.draw(cv);
            }
            return new android.graphics.drawable.BitmapDrawable(a.getResources(), bmp);
        }
        return dr;
    }

    private int iconTaps;
    private long lastIconTap;

    /** 「新版本说明」里点「去换图标」：打开通用页并滚到应用图标。 */
    void revealAppIcon() {
        showPage(R.id.settings_page_general);
        View title = settingsFragment.findViewById(R.id.tv_app_icon_title);
        View scroll = settingsFragment.findViewById(R.id.settings_scroll);
        if (title == null || scroll == null) return;
        scroll.postDelayed(() -> {
            int y = 0;
            for (View v = title; v != null && v != scroll;
                 v = v.getParent() instanceof View ? (View) v.getParent() : null) y += v.getTop();
            scroll.scrollTo(0, Math.max(0, y - Math.round(80 * a.getResources().getDisplayMetrics().density)));
        }, 260);
    }
}
