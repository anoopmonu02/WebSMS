package com.smsweb.sms.services.exam;

import org.apache.poi.ss.usermodel.*;
import org.apache.poi.ss.util.CellRangeAddress;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.math.BigDecimal;
import java.util.*;

/**
 * The Excel form of one marks sheet. Uploading only reads it into the screen; nothing is saved
 * until the user has checked the marks there and pressed Save.
 */
public final class MarkWorkbook {
    private static final String ID = "Ref";
    private static final int FIXED = 5;
    private static final int MAX_ROWS = 2000;
    private static final String UNREADABLE = "The file could not be read. Upload an .xlsx Excel file.";

    private MarkWorkbook() {
    }

    private static String code(MarksData.Sheet sheet) {
        return "marks:" + sheet.classSubjectId() + ":" + sheet.sectionId();
    }

    private static String heading(MarksData.Column c) {
        return c.label() + (c.max() == null ? "" : " (max " + c.max().stripTrailingZeros().toPlainString() + ")")
                + " [" + c.key() + "]";
    }

    public static byte[] write(MarksData.Sheet sheet, String title) {
        try (XSSFWorkbook book = new XSSFWorkbook(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            Sheet page = book.createSheet("Marks");
            Font bold = book.createFont();
            bold.setBold(true);
            CellStyle head = book.createCellStyle();
            head.setFont(bold);
            head.setWrapText(true);
            head.setVerticalAlignment(VerticalAlignment.TOP);
            Row first = page.createRow(0);
            first.createCell(0).setCellValue(code(sheet));
            first.createCell(1).setCellValue(title + " - type marks, or AB for absent. Do not change the first two rows.");
            Row header = page.createRow(1);
            List<String> names = new ArrayList<>(List.of(ID, "Roll No", "S.R. No", "Name", "Father's Name"));
            sheet.columns().forEach(c -> names.add(heading(c)));
            for (int i = 0; i < names.size(); i++) {
                Cell cell = header.createCell(i);
                cell.setCellValue(names.get(i));
                cell.setCellStyle(head);
                page.setColumnWidth(i, 256 * (i == 3 || i == 4 ? 26 : i < FIXED ? 10 : 18));
            }
            int line = 2;
            for (MarksData.Row row : sheet.rows()) {
                Row r = page.createRow(line++);
                r.createCell(0).setCellValue(row.studentId());
                r.createCell(1).setCellValue(row.rollNo());
                r.createCell(2).setCellValue(row.srNo());
                r.createCell(3).setCellValue(row.name());
                r.createCell(4).setCellValue(row.fatherName());
                for (int i = 0; i < sheet.columns().size(); i++) {
                    String value = row.values().getOrDefault(sheet.columns().get(i).key(), "");
                    Cell cell = r.createCell(FIXED + i);
                    if (value.matches("\\d+(\\.\\d+)?")) {
                        cell.setCellValue(Double.parseDouble(value));
                    } else {
                        cell.setCellValue(value);
                    }
                }
            }
            page.setColumnHidden(0, true);
            page.createFreezePane(FIXED, 2);
            page.addMergedRegion(new CellRangeAddress(0, 0, 1, FIXED + sheet.columns().size() - 1));
            book.write(out);
            return out.toByteArray();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    public static MarksData.Upload read(byte[] file, MarksData.Sheet sheet) {
        try (Workbook book = open(file)) {
            Sheet page = book.getSheetAt(0);
            DataFormatter format = new DataFormatter(Locale.ENGLISH);
            if (page.getRow(0) == null || page.getRow(1) == null
                    || !code(sheet).equals(format.formatCellValue(page.getRow(0).getCell(0)).trim())) {
                throw new IllegalArgumentException("This file is not for this subject and section. "
                        + "Download the Excel of this sheet and fill that one.");
            }
            /* Columns are found by their key, so moving them around in Excel does no harm. */
            Map<String, Integer> at = new HashMap<>();
            for (Cell cell : page.getRow(1)) {
                String text = format.formatCellValue(cell).trim();
                if (text.equals(ID)) at.put(ID, cell.getColumnIndex());
                if (text.endsWith("]") && text.contains("[")) {
                    at.put(text.substring(text.lastIndexOf('[') + 1, text.length() - 1), cell.getColumnIndex());
                }
            }
            if (!at.containsKey(ID)) {
                throw new IllegalArgumentException("The heading row was changed. Download the Excel again.");
            }
            if (page.getLastRowNum() > MAX_ROWS) {
                throw new IllegalArgumentException("The file has too many rows.");
            }
            List<String> problems = new ArrayList<>();
            sheet.columns().stream().filter(c -> !at.containsKey(c.key()))
                    .forEach(c -> problems.add("Column " + c.label() + " is not in the file."));
            Map<Long, MarksData.Row> students = new HashMap<>();
            sheet.rows().forEach(r -> students.put(r.studentId(), r));
            List<MarksData.SaveRow> rows = new ArrayList<>();
            Set<Long> seen = new HashSet<>();
            for (int i = 2; i <= page.getLastRowNum(); i++) {
                Row r = page.getRow(i);
                if (r == null) continue;
                String id = text(r.getCell(at.get(ID)), format);
                if (id.isEmpty()) continue;
                MarksData.Row student = id.matches("\\d{1,18}") ? students.get(Long.valueOf(id)) : null;
                if (student == null || !seen.add(student.studentId())) {
                    problems.add("Excel row " + (i + 1) + " does not match a student of this sheet and was skipped.");
                    continue;
                }
                Map<String, String> values = new LinkedHashMap<>();
                for (MarksData.Column c : sheet.columns()) {
                    Integer column = at.get(c.key());
                    if (column == null) continue;
                    String value = text(r.getCell(column), format);
                    /* An empty cell never wipes marks that are already there. */
                    if (!value.isEmpty()) values.put(c.key(), value.length() > 20 ? value.substring(0, 20) : value);
                }
                rows.add(new MarksData.SaveRow(student.studentId(), values));
            }
            long absentFromFile = sheet.rows().stream().filter(r -> !seen.contains(r.studentId())).count();
            if (absentFromFile > 0) problems.add(absentFromFile + " student(s) of this sheet are not in the file.");
            return new MarksData.Upload(rows, problems);
        } catch (IOException e) {
            throw new IllegalArgumentException(UNREADABLE);
        }
    }

    private static Workbook open(byte[] file) {
        try {
            return new XSSFWorkbook(new ByteArrayInputStream(file));
        } catch (Exception e) {
            throw new IllegalArgumentException(UNREADABLE);
        }
    }

    /** The cell as a person sees it; numbers without display rounding, formulas by their last result. */
    private static String text(Cell cell, DataFormatter format) {
        if (cell == null) return "";
        CellType type = cell.getCellType() == CellType.FORMULA ? cell.getCachedFormulaResultType() : cell.getCellType();
        if (type == CellType.NUMERIC) {
            return BigDecimal.valueOf(cell.getNumericCellValue()).stripTrailingZeros().toPlainString();
        }
        return type == CellType.STRING ? cell.getStringCellValue().trim() : "";
    }
}
