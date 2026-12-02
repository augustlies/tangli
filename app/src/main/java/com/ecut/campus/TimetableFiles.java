package com.ecut.campus;

import android.app.Activity;
import android.content.Intent;
import android.net.Uri;
import android.os.Environment;
import android.widget.Toast;

import com.ecut.campus.data.IcsExporter;
import com.ecut.campus.data.Timetable;
import com.ecut.campus.data.TimetableStore;
import com.ecut.campus.data.ExcelTimetableImporter;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/** 课表文件进出（从 MainActivity 拆出）：JSON 备份 / 从备份导入 / 导出 ICS。 */
final class TimetableFiles {
    private TimetableFiles() {}

    static final int REQ_IMPORT_JSON = 2001;
    static final int REQ_IMPORT_EXCEL = 2002;

    static void exportJson(Activity a) {
        Timetable t = TimetableStore.load(a);
        if (t.courses.isEmpty()) {
            Toast.makeText(a, "当前本地课表为空，请先同步或添加课程", Toast.LENGTH_SHORT).show();
            return;
        }
        try {
            String json = TimetableStore.exportJson(t);
            String date = new SimpleDateFormat("yyyyMMdd_HHmm", Locale.US).format(new Date());
            String fileName = "timetable_" + date + ".json";

            File dir = new File(Environment.getExternalStoragePublicDirectory(
                    Environment.DIRECTORY_DOWNLOADS), "Tangli");
            if (!dir.exists() && !dir.mkdirs()) dir = a.getExternalFilesDir(null);
            File outFile = new File(dir, fileName);
            try (FileOutputStream fos = new FileOutputStream(outFile)) {
                fos.write(json.getBytes(StandardCharsets.UTF_8));
                fos.flush();
            }
            Toast.makeText(a, "已导出至：" + outFile.getAbsolutePath(), Toast.LENGTH_LONG).show();
        } catch (Exception e) {
            Toast.makeText(a, "导出失败：" + e.getMessage(), Toast.LENGTH_SHORT).show();
        }
    }

    static void pickImport(Activity a) {
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType("*/*");
        try {
            a.startActivityForResult(intent, REQ_IMPORT_JSON);
        } catch (Exception e) {
            Toast.makeText(a, "无法打开文件选择器", Toast.LENGTH_SHORT).show();
        }
    }

    static void pickExcelImport(Activity a) {
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet");
        try {
            a.startActivityForResult(intent, REQ_IMPORT_EXCEL);
        } catch (Exception e) {
            Toast.makeText(a, "无法打开文件选择器", Toast.LENGTH_SHORT).show();
        }
    }

    /** Import one XLSX workbook and ask before merging its detected courses into the active semester. */
    static boolean importExcelFrom(Activity a, Uri uri) {
        if (uri == null) return false;
        try (InputStream is = a.getContentResolver().openInputStream(uri)) {
            Timetable local = TimetableStore.load(a);
            ExcelTimetableImporter.Result result = ExcelTimetableImporter.readXlsx(is, local.semester);
            StringBuilder message = new StringBuilder("识别到 ")
                    .append(result.timetable.courses.size()).append(" 门课程，")
                    .append(result.rowsRead).append(" 行课程记录。\n")
                    .append("将合并到当前学期的本地课表；重复导入同一 Excel 课程会更新，自定义课程保留。");
            for (String warning : result.warnings) message.append("\n\n").append(warning);
            new androidx.appcompat.app.AlertDialog.Builder(a)
                    .setTitle("确认导入 Excel 课表")
                    .setMessage(message.toString())
                    .setNegativeButton("取消", null)
                    .setPositiveButton("导入", (dialog, which) -> {
                        try {
                            Timetable merged = TimetableStore.mergeImport(TimetableStore.load(a), result.timetable);
                            if (!TimetableStore.save(a, merged)) throw new java.io.IOException("课表保存失败，请重试");
                            ClassWidget.updateAll(a.getApplicationContext());
                            Toast.makeText(a, "已导入 " + result.timetable.courses.size() + " 门课程", Toast.LENGTH_SHORT).show();
                            if (a instanceof MainActivity) {
                                ((MainActivity) a).refreshTimetableTab();
                                ((MainActivity) a).refreshSettingsTab();
                            }
                        } catch (Exception e) {
                            DiagLog.error(a, "import", "Excel 课表导入失败", e);
                            DiagLog.failDialog(a, "Excel 课表没导进来", "原因：" + e.getMessage());
                        }
                    }).show();
            return true;
        } catch (Exception e) {
            DiagLog.error(a, "import", "Excel 课表文件解析失败", e);
            DiagLog.failDialog(a, "Excel 课表没导进来", "原因：" + e.getMessage());
            return false;
        }
    }

    /** 读选中的 JSON 备份并合并进当前课表。成功返回 true（已提示）。 */
    static boolean importFrom(Activity a, Uri uri) {
        if (uri == null) return false;
        try (InputStream is = a.getContentResolver().openInputStream(uri);
             ByteArrayOutputStream bos = new ByteArrayOutputStream()) {
            if (is != null) {
                byte[] buf = new byte[8192];
                int n;
                while ((n = is.read(buf)) > 0) {
                    if (bos.size() > TimetableStore.MAX_IMPORT_CHARS - n) {
                        throw new java.io.IOException("课表文件超过大小限制");
                    }
                    bos.write(buf, 0, n);
                }
            }
            String json = bos.toString("UTF-8");
            Timetable imported = TimetableStore.importJson(json);
            Timetable merged = TimetableStore.mergeImport(TimetableStore.load(a), imported);
            if (!TimetableStore.save(a, merged)) {
                throw new java.io.IOException("课表保存失败，请重试");
            }
            ClassWidget.updateAll(a.getApplicationContext());
            Toast.makeText(a, "导入成功：共 " + merged.courses.size() + " 门课程",
                    Toast.LENGTH_SHORT).show();
            return true;
        } catch (Exception e) {
            DiagLog.error(a, "import", "课表文件导入失败", e);
            DiagLog.failDialog(a, "课表文件没导进来", "原因：" + e.getMessage());
            return false;
        }
    }

    /** 导出当前学期课表为 ICS 并弹出系统分享。 */
    static void exportIcs(Activity a, Timetable t, ScheduleSettings schedule) {
        if (t == null || t.semester == null) {
            Toast.makeText(a, "暂无可导出的课表", Toast.LENGTH_SHORT).show();
            return;
        }
        String start = WeekMath.effectiveStart(t.semester.startDate, t.semester.id, Schools.current(a).isEcut());
        if (start == null || start.isEmpty()) {
            Toast.makeText(a, "先在「课表设置」里设置第一周日期，才能导出日历", Toast.LENGTH_LONG).show();
            return;
        }
        String label = t.semester.name + " · 烫梨课表";
        String origStart = t.semester.startDate;
        String ics;
        try {
            t.semester.startDate = start;
            ics = IcsExporter.export(t, schedule, label);
        } finally {
            t.semester.startDate = origStart;
        }
        if (ics == null || ics.isEmpty()) {
            Toast.makeText(a, "导出失败：课表为空或日期无效", Toast.LENGTH_SHORT).show();
            return;
        }
        try {
            String safeName = t.semester.id.replaceAll("[^A-Za-z0-9_-]", "_");
            File out = ShareFiles.exportFile(a, "tangli_" + safeName + ".ics");
            try (FileOutputStream fos = new FileOutputStream(out)) {
                fos.write(ics.getBytes(StandardCharsets.UTF_8));
            }
            ShareFiles.send(a, out, "text/calendar", null, "分享课表日历");
        } catch (Exception e) {
            Toast.makeText(a, "导出失败：" + e.getMessage(), Toast.LENGTH_LONG).show();
        }
    }
}
