package com.ecut.campus.data;

import org.json.JSONException;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import javax.xml.parsers.DocumentBuilderFactory;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.NodeList;

/** Bounded XLSX reader for timetable spreadsheets. One row represents one class session. */
public final class ExcelTimetableImporter {
    private static final int MAX_COMPRESSED = 8 * 1024 * 1024;
    private static final int MAX_UNCOMPRESSED = 16 * 1024 * 1024;
    private static final int MAX_ROWS = 5000;
    private static final int MAX_COLUMNS = 128;

    private ExcelTimetableImporter() {}

    public static final class Result {
        public final Timetable timetable;
        public final int rowsRead;
        public final List<String> warnings;
        Result(Timetable timetable, int rowsRead, List<String> warnings) {
            this.timetable = timetable;
            this.rowsRead = rowsRead;
            this.warnings = warnings;
        }
    }

    /** Read the first worksheet of a standard .xlsx file (legacy binary .xls is unsupported). */
    public static Result readXlsx(InputStream input, Timetable.Semester semester) throws Exception {
        if (input == null) throw new IOException("文件无法读取");
        ByteArrayOutputStream compressed = new ByteArrayOutputStream();
        byte[] buffer = new byte[8192];
        int read;
        while ((read = input.read(buffer)) != -1) {
            if (compressed.size() > MAX_COMPRESSED - read) throw new IOException("Excel 文件超过 8 MB 限制");
            compressed.write(buffer, 0, read);
        }
        Map<String, byte[]> entries = new HashMap<>();
        int total = 0;
        int entryCount = 0;
        try (ZipInputStream zip = new ZipInputStream(new ByteArrayInputStream(compressed.toByteArray()))) {
            ZipEntry entry;
            while ((entry = zip.getNextEntry()) != null) {
                if (++entryCount > 256) throw new IOException("Excel 文件包含过多内容项");
                String name = entry.getName();
                if (name.startsWith("/") || name.contains("../")) throw new IOException("Excel 文件结构无效");
                if (name.equals("xl/sharedStrings.xml") || name.equals("xl/workbook.xml")
                        || name.equals("xl/_rels/workbook.xml.rels") || name.matches("xl/worksheets/sheet[0-9]+\\.xml")) {
                    ByteArrayOutputStream out = new ByteArrayOutputStream();
                    int n;
                    while ((n = zip.read(buffer)) != -1) {
                        total += n;
                        if (total > MAX_UNCOMPRESSED) throw new IOException("Excel 解压后超过大小限制");
                        out.write(buffer, 0, n);
                    }
                    entries.put(name, out.toByteArray());
                } else {
                    int n;
                    while ((n = zip.read(buffer)) != -1) {
                        total += n;
                        if (total > MAX_UNCOMPRESSED) throw new IOException("Excel 解压后超过大小限制");
                    }
                }
                zip.closeEntry();
                if (entries.size() > 32) throw new IOException("Excel 工作表过多");
            }
        }
        String firstSheet = firstSheetPath(entries);
        byte[] sheet = firstSheet == null ? entries.get("xl/worksheets/sheet1.xml") : entries.get(firstSheet);
        if (sheet == null) throw new IOException("没有找到 Excel 工作表");
        List<String> shared = parseSharedStrings(entries.get("xl/sharedStrings.xml"));
        return parseRows(parseSheet(sheet, shared), semester);
    }

    /** Parse a table whose first row contains flexible Chinese or English column names. */
    public static Result parseRows(List<List<String>> rows, Timetable.Semester semester) throws Exception {
        if (rows == null || rows.isEmpty()) throw new JSONException("Excel 表格为空");
        if (semester == null || semester.id == null || semester.id.trim().isEmpty()) {
            throw new JSONException("请先设置当前学期，再导入 Excel");
        }
        int headerRow = -1;
        Map<String, Integer> columns = null;
        for (int r = 0; r < Math.min(rows.size(), 20); r++) {
            Map<String, Integer> candidate = columns(rows.get(r));
            if (candidate.containsKey("name") && candidate.containsKey("day")
                    && candidate.containsKey("section")) {
                headerRow = r;
                columns = candidate;
                break;
            }
        }
        if (columns == null) {
            List<List<String>> normalized = gridToRows(rows);
            if (normalized != null) return parseRows(normalized, semester);
            throw new JSONException("没识别出课表格式。支持带表头的课程明细表，或星期为列、节次为行的网格课表");
        }

        Timetable out = new Timetable();
        out.semester = new Timetable.Semester(semester.id, semester.name, semester.startDate, semester.totalWeeks);
        out.semester.startDateTouched = semester.startDateTouched;
        out.semester.sortOrder = semester.sortOrder;
        Map<String, Timetable.Course> byCourse = new LinkedHashMap<>();
        List<String> warnings = new ArrayList<>();
        int read = 0, skipped = 0;
        for (int r = headerRow + 1; r < rows.size(); r++) {
            List<String> row = rows.get(r);
            String name = value(row, columns, "name");
            if (name.isEmpty()) continue;
            read++;
            int day = parseDay(value(row, columns, "day"));
            int[] sections = parseSections(value(row, columns, "section"));
            if (day < 1 || day > 7 || sections == null) { skipped++; continue; }
            String rawWeeks = value(row, columns, "weeks");
            if (rawWeeks.isEmpty()) {
                rawWeeks = "1-" + Math.max(1, Math.min(99, semester.totalWeeks)) + "周";
            }
            WeekRange.Parsed parsed = WeekRange.parse(rawWeeks);
            if (!parsed.ok()) { skipped++; continue; }
            String teacher = value(row, columns, "teacher");
            String groupKey = normalize(name) + "|" + normalize(teacher);
            Timetable.Course course = byCourse.get(groupKey);
            if (course == null) {
                course = new Timetable.Course();
                course.name = name;
                course.teacher = teacher;
                course.key = "excel_" + digest(groupKey).substring(0, 20);
                course.source = Timetable.SOURCE_IMPORT;
                course.credit = parseCredit(value(row, columns, "credit"));
                byCourse.put(groupKey, course);
                out.courses.add(course);
            }
            Timetable.Session session = new Timetable.Session();
            session.dayOfWeek = day;
            session.startSection = sections[0];
            session.endSection = sections[1];
            session.location = value(row, columns, "location");
            session.weeks.addAll(parsed.weeks);
            session.weeksRaw = rawWeeks;
            course.sessions.add(session);
        }
        if (out.courses.isEmpty()) throw new JSONException("没有导入课程；请检查星期和节次是否能识别");
        for (Timetable.Course course : out.courses) coalesceAdjacentSessions(course.sessions);
        if (skipped > 0) warnings.add("有 " + skipped + " 行的星期或节次无法识别，已跳过");
        return new Result(out, read, warnings);
    }

    private static Map<String, Integer> columns(List<String> row) {
        Map<String, Integer> out = new HashMap<>();
        for (int i = 0; i < row.size(); i++) {
            String h = normalize(row.get(i)).replace(" ", "");
            if (matches(h, "课程名称", "课程", "课程名", "科目", "course", "coursename", "subject")) out.put("name", i);
            else if (matches(h, "星期", "周几", "星期几", "上课星期", "day", "weekday")) out.put("day", i);
            else if (matches(h, "节次", "上课节次", "课时", "节数", "section", "sections", "period")) out.put("section", i);
            else if (matches(h, "周次", "上课周次", "上课周", "weeks", "week")) out.put("weeks", i);
            else if (matches(h, "教师", "老师", "任课教师", "teacher", "instructor")) out.put("teacher", i);
            else if (matches(h, "教室", "地点", "上课地点", "教室地点", "location", "room")) out.put("location", i);
            else if (matches(h, "学分", "credit", "credits")) out.put("credit", i);
        }
        return out;
    }

    /** Convert common weekday-column/section-row timetables to the normalized row format. */
    private static List<List<String>> gridToRows(List<List<String>> rows) {
        int header = -1;
        Map<Integer, Integer> days = new LinkedHashMap<>();
        for (int r = 0; r < Math.min(rows.size(), 30); r++) {
            Map<Integer, Integer> found = new LinkedHashMap<>();
            List<String> row = rows.get(r);
            for (int c = 0; c < row.size(); c++) {
                int day = parseDay(row.get(c));
                if (day > 0 && day < 8) found.put(c, day);
            }
            if (found.size() >= 3) { header = r; days = found; break; }
        }
        if (header < 0) return null;
        int sectionColumn = 0;
        List<String> headerCells = rows.get(header);
        int firstDayColumn = days.keySet().iterator().next();
        for (int c = 0; c < Math.min(firstDayColumn, headerCells.size()); c++) {
            String h = normalize(headerCells.get(c));
            if (h.contains("节") || h.contains("section") || h.contains("period")) { sectionColumn = c; break; }
            sectionColumn = c;
        }
        List<List<String>> out = new ArrayList<>();
        out.add(java.util.Arrays.asList("课程名称", "星期", "节次", "周次", "教师", "教室"));
        for (int r = header + 1; r < rows.size(); r++) {
            List<String> row = rows.get(r);
            if (sectionColumn >= row.size()) continue;
            int[] section = parseSections(row.get(sectionColumn));
            if (section == null) continue;
            for (Map.Entry<Integer, Integer> day : days.entrySet()) {
                if (day.getKey() >= row.size()) continue;
                String cell = row.get(day.getKey());
                if (cell == null || cell.trim().isEmpty()) continue;
                String[] lines = cell.replace('\r', '\n').split("\\n+");
                String name = "", teacher = "", room = "", weeks = "";
                for (String line : lines) {
                    String part = line.trim();
                    if (part.isEmpty()) continue;
                    String value = afterLabel(part, "教师", "老师", "任课教师");
                    if (value != null) { teacher = value; continue; }
                    value = afterLabel(part, "教室", "地点", "上课地点");
                    if (value != null) { room = value; continue; }
                    if (part.matches(".*[0-9０-９].*周.*") && weeks.isEmpty()) { weeks = part; continue; }
                    if (name.isEmpty()) name = part;
                    else if (teacher.isEmpty()) teacher = part;
                }
                if (!name.isEmpty()) out.add(java.util.Arrays.asList(name, String.valueOf(day.getValue()),
                        section[0] == section[1] ? String.valueOf(section[0]) : section[0] + "-" + section[1],
                        weeks, teacher, room));
            }
        }
        return out.size() > 1 ? out : null;
    }

    private static String afterLabel(String line, String... labels) {
        for (String label : labels) {
            if (line.startsWith(label)) {
                String value = line.substring(label.length()).replaceFirst("^[：:]", "").trim();
                return value.isEmpty() ? null : value;
            }
        }
        return null;
    }

    private static boolean matches(String h, String... options) {
        for (String option : options) if (h.equals(normalize(option).replace(" ", ""))) return true;
        return false;
    }

    private static String value(List<String> row, Map<String, Integer> columns, String key) {
        Integer i = columns.get(key);
        return i == null || i < 0 || i >= row.size() || row.get(i) == null ? "" : row.get(i).trim();
    }

    private static int parseDay(String text) {
        String s = text == null ? "" : text.trim().toLowerCase(Locale.ROOT)
                .replace(" ", "").replace("星期", "周").replace("礼拜", "周");
        String[] cn = {"一", "二", "三", "四", "五", "六", "日"};
        for (int i = 0; i < cn.length; i++) if (s.contains("周" + cn[i])) return i + 1;
        if (s.contains("周天") || s.contains("周日") || s.contains("sunday")) return 7;
        if (s.contains("monday")) return 1;
        if (s.contains("tuesday")) return 2;
        if (s.contains("wednesday")) return 3;
        if (s.contains("thursday")) return 4;
        if (s.contains("friday")) return 5;
        if (s.contains("saturday")) return 6;
        String digits = s.replaceAll("[^0-9]", "");
        try { return Integer.parseInt(digits); } catch (Exception ignored) { return -1; }
    }

    private static int[] parseSections(String text) {
        if (text == null) return null;
        String s = text.trim().replace("第", "").replace("节", "").replace(" ", "");
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("([0-9]{1,2})(?:[-~—至]([0-9]{1,2}))?").matcher(s);
        if (!m.find()) return null;
        try {
            int a = Integer.parseInt(m.group(1));
            int b = m.group(2) == null ? a : Integer.parseInt(m.group(2));
            if (a < 1 || b < a || b > 30) return null;
            return new int[]{a, b};
        } catch (NumberFormatException e) { return null; }
    }

    private static double parseCredit(String text) {
        try { return text == null || text.trim().isEmpty() ? 0 : Double.parseDouble(text.trim()); }
        catch (NumberFormatException e) { return 0; }
    }

    private static String normalize(String value) { return value == null ? "" : value.trim().toLowerCase(Locale.ROOT); }

    private static String digest(String input) throws Exception {
        byte[] bytes = MessageDigest.getInstance("SHA-256").digest(input.getBytes(StandardCharsets.UTF_8));
        StringBuilder out = new StringBuilder();
        for (byte b : bytes) out.append(String.format(Locale.US, "%02x", b & 0xff));
        return out.toString();
    }

    private static List<String> parseSharedStrings(byte[] xml) throws Exception {
        List<String> out = new ArrayList<>();
        if (xml == null) return out;
        NodeList strings = parseXml(xml).getElementsByTagName("si");
        for (int i = 0; i < strings.getLength(); i++) {
            Element item = (Element) strings.item(i);
            NodeList parts = item.getElementsByTagName("t");
            StringBuilder value = new StringBuilder();
            for (int j = 0; j < parts.getLength(); j++) value.append(parts.item(j).getTextContent());
            out.add(value.toString());
        }
        return out;
    }

    private static String firstSheetPath(Map<String, byte[]> entries) throws Exception {
        byte[] workbook = entries.get("xl/workbook.xml");
        byte[] relations = entries.get("xl/_rels/workbook.xml.rels");
        if (workbook == null || relations == null) return null;
        String relId = null;
        NodeList sheetNodes = parseXml(workbook).getElementsByTagName("sheet");
        if (sheetNodes.getLength() > 0) {
            Element first = (Element) sheetNodes.item(0);
            relId = first.getAttributeNS("http://schemas.openxmlformats.org/officeDocument/2006/relationships", "id");
        }
        if (relId == null) return null;
        NodeList relationshipNodes = parseXml(relations).getElementsByTagName("Relationship");
        for (int i = 0; i < relationshipNodes.getLength(); i++) {
            Element relation = (Element) relationshipNodes.item(i);
            if (!relId.equals(relation.getAttribute("Id"))) continue;
            String target = relation.getAttribute("Target");
            if (target == null || target.contains("..")) return null;
            return target.startsWith("/") ? target.substring(1) : "xl/" + target;
        }
        return null;
    }

    private static List<List<String>> parseSheet(byte[] xml, List<String> shared) throws Exception {
        List<List<String>> rows = new ArrayList<>();
        Document document = parseXml(xml);
        NodeList rowNodes = document.getElementsByTagName("row");
        if (rowNodes.getLength() > MAX_ROWS) throw new IOException("Excel 行数超过限制");
        for (int i = 0; i < rowNodes.getLength(); i++) {
            Element rowElement = (Element) rowNodes.item(i);
            int rowNumber = i + 1;
            try { rowNumber = Integer.parseInt(rowElement.getAttribute("r")); } catch (Exception ignored) {}
            if (rowNumber < 1 || rowNumber > MAX_ROWS) throw new IOException("Excel 行号超出限制");
            while (rows.size() < rowNumber - 1) rows.add(new ArrayList<String>());
            List<String> row = new ArrayList<>();
            NodeList cells = rowElement.getElementsByTagName("c");
            for (int j = 0; j < cells.getLength(); j++) {
                Element cell = (Element) cells.item(j);
                int col = columnIndex(cell.getAttribute("r"));
                if (col >= MAX_COLUMNS) throw new IOException("Excel 列数超过限制");
                while (row.size() <= col) row.add("");
                String type = cell.getAttribute("t");
                String value = "";
                NodeList values = cell.getElementsByTagName("v");
                if (values.getLength() > 0) value = values.item(0).getTextContent();
                else if ("inlineStr".equals(type)) {
                    NodeList text = cell.getElementsByTagName("t");
                    StringBuilder joined = new StringBuilder();
                    for (int k = 0; k < text.getLength(); k++) joined.append(text.item(k).getTextContent());
                    value = joined.toString();
                }
                if ("s".equals(type)) {
                    try { row.set(col, shared.get(Integer.parseInt(value))); } catch (Exception e) { row.set(col, ""); }
                } else row.set(col, value);
            }
            rows.add(row);
        }
        // Excel stores a merged block only in its upper-left cell. Expand its value across
        // the covered cells so vertical course blocks remain importable in grid timetables.
        NodeList merges = document.getElementsByTagName("mergeCell");
        for (int i = 0; i < merges.getLength(); i++) {
            String ref = ((Element) merges.item(i)).getAttribute("ref");
            String[] ends = ref.split(":");
            if (ends.length != 2) continue;
            int[] start = cellPosition(ends[0]), end = cellPosition(ends[1]);
            if (start == null || end == null) continue;
            int sourceRow = start[1] - 1, sourceCol = start[0];
            if (sourceRow < 0 || sourceRow >= rows.size() || sourceCol >= rows.get(sourceRow).size()) continue;
            String value = rows.get(sourceRow).get(sourceCol);
            for (int r = sourceRow; r < Math.min(end[1], MAX_ROWS); r++) {
                while (rows.size() <= r) rows.add(new ArrayList<String>());
                List<String> target = rows.get(r);
                for (int c = start[0]; c <= Math.min(end[0], MAX_COLUMNS - 1); c++) {
                    while (target.size() <= c) target.add("");
                    if (r != sourceRow || c != sourceCol) target.set(c, value);
                }
            }
        }
        return rows;
    }

    private static int columnIndex(String ref) throws IOException {
        if (ref == null || ref.isEmpty()) throw new IOException("Excel 单元格坐标无效");
        int result = 0, i = 0;
        while (i < ref.length() && Character.isLetter(ref.charAt(i))) result = result * 26 + Character.toUpperCase(ref.charAt(i++)) - 'A' + 1;
        if (i == 0) throw new IOException("Excel 单元格坐标无效");
        return result - 1;
    }

    private static int[] cellPosition(String ref) {
        if (ref == null) return null;
        try {
            int col = columnIndex(ref);
            int i = 0;
            while (i < ref.length() && Character.isLetter(ref.charAt(i))) i++;
            int row = Integer.parseInt(ref.substring(i));
            return new int[]{col, row};
        } catch (Exception e) { return null; }
    }

    private static void coalesceAdjacentSessions(List<Timetable.Session> sessions) {
        sessions.sort((a, b) -> {
            int day = Integer.compare(a.dayOfWeek, b.dayOfWeek);
            return day != 0 ? day : Integer.compare(a.startSection, b.startSection);
        });
        for (int i = 1; i < sessions.size();) {
            Timetable.Session prev = sessions.get(i - 1), current = sessions.get(i);
            if (prev.dayOfWeek == current.dayOfWeek && prev.endSection + 1 == current.startSection
                    && prev.weeks.equals(current.weeks) && prev.location.equals(current.location)
                    && prev.teacher.equals(current.teacher) && prev.timeStart.equals(current.timeStart)
                    && prev.timeEnd.equals(current.timeEnd)) {
                prev.endSection = current.endSection;
                sessions.remove(i);
            } else i++;
        }
    }

    private static Document parseXml(byte[] xml) throws Exception {
        DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
        factory.setNamespaceAware(true);
        factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
        factory.setFeature("http://xml.org/sax/features/external-general-entities", false);
        factory.setFeature("http://xml.org/sax/features/external-parameter-entities", false);
        factory.setExpandEntityReferences(false);
        try { factory.setAttribute("http://javax.xml.XMLConstants/property/accessExternalDTD", ""); } catch (IllegalArgumentException ignored) {}
        try { factory.setAttribute("http://javax.xml.XMLConstants/property/accessExternalSchema", ""); } catch (IllegalArgumentException ignored) {}
        return factory.newDocumentBuilder().parse(new ByteArrayInputStream(xml));
    }
}
