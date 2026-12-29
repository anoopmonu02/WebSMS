package com.smsweb.sms.services.exam;

import java.math.BigDecimal;
import java.util.List;

/** What the printed report cards of one grade need. */
public final class ReportCardData {
    private ReportCardData() {
    }

    /** percent is empty when attendance was never taken for the student's section. */
    public record Attendance(String percent) {
    }

    /** papers has one entry per paper row of the card; "-" where the subject has no such paper. */
    public record Line(String subject, boolean counted, List<String> papers, String max, String obtained,
                       boolean failed) {
    }

    public record GradeLine(String subject, String grade) {
    }

    public record Card(Integer rollNo, String srNo, String name, String fatherName, String section,
                       List<Line> lines, List<GradeLine> grades, String total, String maxTotal, String percent,
                       String result, String division, Integer rank, Attendance attendance) {

        /** 1st, 2nd, 3rd ... or "-" when the student has no rank. */
        public String rankText() {
            if (rank == null) return "-";
            int lastTwo = rank % 100;
            String suffix = lastTwo >= 11 && lastTwo <= 13 ? "th"
                    : switch (rank % 10) {
                        case 1 -> "st";
                        case 2 -> "nd";
                        case 3 -> "rd";
                        default -> "th";
                    };
            return rank + suffix;
        }
    }

    /** papers are the row headings: each written paper, then Practical / Oral on one line. */
    public record Cards(List<Card> cards, List<String> papers, boolean someNotCounted, List<String> warnings) {
    }

    static String number(BigDecimal value) {
        return value == null ? "" : value.stripTrailingZeros().toPlainString();
    }
}
