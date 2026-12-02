package com.ecut.campus.data;

import org.junit.Test;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.util.Arrays;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;
import static org.junit.Assert.*;

public class ExcelTimetableImporterTest {
    private Timetable.Semester semester() {
        return new Timetable.Semester("2026-2027-1", "2026-2027 学年第一学期", "2026-09-01", 20);
    }

    @Test public void acceptsChineseAndEnglishHeaderAliasesAndGroupsSessions() throws Exception {
        ExcelTimetableImporter.Result r = ExcelTimetableImporter.parseRows(Arrays.asList(
                Arrays.asList("课程名称", "星期", "节次", "周次", "老师", "教室", "学分"),
                Arrays.asList("高等数学", "星期一", "第1-2节", "1-16周(单)", "老师A", "教101", "4.0"),
                Arrays.asList("高等数学", "周三", "3~4", "1-16周(双)", "老师A", "教102", "4.0"),
                Arrays.asList("英语", "Friday", "5", "", "Teacher B", "Room 2", "2.5")
        ), semester());
        assertEquals(3, r.rowsRead);
        assertEquals(2, r.timetable.courses.size());
        Timetable.Course math = r.timetable.courses.get(0);
        assertEquals("高等数学", math.name);
        assertEquals(2, math.sessions.size());
        assertEquals(Arrays.asList(1, 3, 5), math.sessions.get(0).weeks.subList(0, 3));
        assertEquals("教102", math.sessions.get(1).location);
        assertEquals(Timetable.SOURCE_IMPORT, math.source);
        assertEquals(20, r.timetable.courses.get(1).sessions.get(0).weeks.size());
    }

    @Test public void skipsUnrecognizedRowsAndRejectsUnrecognizedWorkbookShape() throws Exception {
        ExcelTimetableImporter.Result r = ExcelTimetableImporter.parseRows(Arrays.asList(
                Arrays.asList("课程", "周几", "上课节次"),
                Arrays.asList("地质学", "星期二", "1-2节"),
                Arrays.asList("损坏行", "未知", "待定")
        ), semester());
        assertEquals(1, r.timetable.courses.size());
        assertEquals(1, r.warnings.size());
        try {
            ExcelTimetableImporter.parseRows(Arrays.asList(Arrays.asList("A", "B"), Arrays.asList("课程", "内容")), semester());
            fail("expected format error");
        } catch (org.json.JSONException expected) {
            assertTrue(expected.getMessage().contains("没识别出课表格式"));
        }
    }

    @Test public void recognizesWeekdayColumnGrid() throws Exception {
        ExcelTimetableImporter.Result r = ExcelTimetableImporter.parseRows(Arrays.asList(
                Arrays.asList("节次", "星期一", "星期二", "星期三", "星期四", "星期五"),
                Arrays.asList("1-2", "课程甲\n老师：老师A\n教室：教101\n1-16周", "", "", "", ""),
                Arrays.asList("3-4", "", "课程乙\n任课教师：老师B\n地点：实验室\n5-12周", "", "", "")
        ), semester());
        assertEquals(2, r.timetable.courses.size());
        assertEquals(1, r.timetable.courses.get(0).sessions.get(0).dayOfWeek);
        assertEquals(1, r.timetable.courses.get(0).sessions.get(0).startSection);
        assertEquals(2, r.timetable.courses.get(0).sessions.get(0).endSection);
        assertEquals("教101", r.timetable.courses.get(0).sessions.get(0).location);
        assertEquals(2, r.timetable.courses.get(1).sessions.get(0).dayOfWeek);
        assertEquals("老师B", r.timetable.courses.get(1).teacher);
    }

    @Test public void readsFirstWorksheetByWorkbookRelationship() throws Exception {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (ZipOutputStream zip = new ZipOutputStream(bytes)) {
            put(zip, "xl/workbook.xml", "<workbook xmlns:r='http://schemas.openxmlformats.org/officeDocument/2006/relationships'><sheets><sheet name='Schedule' sheetId='2' r:id='rId5'/></sheets></workbook>");
            put(zip, "xl/_rels/workbook.xml.rels", "<Relationships><Relationship Id='rId5' Target='worksheets/sheet2.xml'/></Relationships>");
            put(zip, "xl/sharedStrings.xml", "<sst><si><t>课程名称</t></si><si><t>星期</t></si><si><t>节次</t></si><si><t>周次</t></si><si><t>教师</t></si><si><t>教室</t></si><si><t>地质学</t></si><si><t>星期四</t></si><si><t>1-2</t></si><si><t>1-16周</t></si><si><t>老师A</t></si><si><t>教101</t></si></sst>");
            put(zip, "xl/worksheets/sheet2.xml", "<worksheet><sheetData><row r='1'><c r='A1' t='s'><v>0</v></c><c r='B1' t='s'><v>1</v></c><c r='C1' t='s'><v>2</v></c><c r='D1' t='s'><v>3</v></c><c r='E1' t='s'><v>4</v></c><c r='F1' t='s'><v>5</v></c></row><row r='2'><c r='A2' t='s'><v>6</v></c><c r='B2' t='s'><v>7</v></c><c r='C2' t='s'><v>8</v></c><c r='D2' t='s'><v>9</v></c><c r='E2' t='s'><v>10</v></c><c r='F2' t='s'><v>11</v></c></row></sheetData></worksheet>");
        }
        ExcelTimetableImporter.Result r = ExcelTimetableImporter.readXlsx(new ByteArrayInputStream(bytes.toByteArray()), semester());
        assertEquals(1, r.timetable.courses.size());
        assertEquals("地质学", r.timetable.courses.get(0).name);
        assertEquals(4, r.timetable.courses.get(0).sessions.get(0).dayOfWeek);
        assertEquals("教101", r.timetable.courses.get(0).sessions.get(0).location);
    }

    private static void put(ZipOutputStream zip, String name, String contents) throws Exception {
        zip.putNextEntry(new ZipEntry(name));
        zip.write(contents.getBytes(java.nio.charset.StandardCharsets.UTF_8));
        zip.closeEntry();
    }
}
