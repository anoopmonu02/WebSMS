package com.smsweb.sms.services.exam;

import java.math.BigDecimal;
import java.util.List;

/** What the blank mark sheet, the tabulation register and the result analysis print. */
public final class RegisterData {
    private RegisterData() {
    }

    /* ── Blank mark sheet ────────────────────────────────────────────────── */

    public record MarkLine(Integer rollNo, String srNo, String name) {
    }

    public record MarkSheet(String subject, String section, String total, List<MarkLine> lines) {
    }

    public record MarkSheets(List<MarkSheet> sheets) {
    }

    /* ── Marks check list ────────────────────────────────────────────────── */

    public record CheckHead(String title, String max) {
    }

    public record CheckCell(String value, boolean low) {
    }

    public record CheckLine(Integer rollNo, List<CheckCell> cells) {
    }

    public record CheckSection(String section, List<CheckLine> lines) {
    }

    /** pending names the subject and section sheets that are not submitted yet. */
    public record CheckList(List<CheckHead> heads, List<CheckSection> sections, List<String> pending) {
    }

    /* ── Tabulation register ─────────────────────────────────────────────── */

    /** note says what the figures in a cell are made of, such as "Theory + Practical". */
    public record Head2(String subject, String max, String note, boolean graded, boolean counted) {
    }

    public record TabCell(String value, String parts, boolean failed) {
    }

    public record TabLine(Integer rollNo, String srNo, String name, String fatherName, List<TabCell> cells,
                          String total, String percent, String result, String division, Integer rank, String photo) {
    }

    public record TabSection(String section, List<TabLine> lines) {
    }

    public record Tabulation(List<Head2> heads, String max, List<TabSection> sections, boolean someNotCounted,
                             List<String> warnings) {
    }

    /* ── Result analysis ─────────────────────────────────────────────────── */

    /** appeared is students less the absent; percent is passed out of appeared. */
    public record Count(String name, int students, int appeared, int passed, int failed, int absent, String percent) {
    }

    public record SubjectCount(String name, String max, int appeared, int passed, int failed, String percent,
                               String highest, String average) {
    }

    public record Tally(String label, List<Integer> counts, int total) {
    }

    public record Topper(int rank, Integer rollNo, String name, String fatherName, String section, String total,
                         String percent, String photo) {
    }

    public record Analysis(List<Count> sections, Count grade, List<SubjectCount> subjects, List<String> sectionNames,
                           List<Tally> divisions, List<String> gradeLabels, List<Tally> gradeSubjects,
                           List<Topper> toppers, String max, List<String> warnings) {
    }

    /** 14.5 is written 14½, as teachers write it. */
    static String marks(BigDecimal value) {
        if (value == null) {
            return "";
        }
        BigDecimal[] split = value.divideAndRemainder(BigDecimal.ONE);
        if (split[1].compareTo(new BigDecimal("0.5")) == 0) {
            return (split[0].signum() == 0 ? "" : split[0].toBigInteger().toString()) + "\u00bd";
        }
        return ReportCardData.number(value);
    }
}
