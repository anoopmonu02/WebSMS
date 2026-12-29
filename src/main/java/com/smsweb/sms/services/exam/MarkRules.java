package com.smsweb.sms.services.exam;

import java.math.BigDecimal;
import java.util.List;
import java.util.Locale;

/** What may be typed into a marks cell, and how it is written back. */
public final class MarkRules {
    public static final String ABSENT = "AB";

    private MarkRules() {
    }

    /** marks and grade are both null when the cell is empty or the student was absent. */
    public record Value(BigDecimal marks, String grade, boolean absent) {
        public boolean empty() {
            return marks == null && grade == null && !absent;
        }

        public String text() {
            if (absent) {
                return ABSENT;
            }
            if (grade != null) {
                return grade;
            }
            return marks == null ? "" : marks.stripTrailingZeros().toPlainString();
        }
    }

    /** grades is null for a marks cell; otherwise the labels that may be chosen. */
    public static Value parse(String typed, BigDecimal max, boolean halfMarks, List<String> grades) {
        String text = typed == null ? "" : typed.trim();
        if (text.isEmpty()) {
            return new Value(null, null, false);
        }
        String upper = text.toUpperCase(Locale.ROOT);
        if (upper.equals(ABSENT) || upper.equals("ABSENT")) {
            return new Value(null, null, true);
        }
        if (grades != null) {
            return grades.stream().filter(g -> g.equalsIgnoreCase(text)).findFirst()
                    .map(g -> new Value(null, g, false))
                    .orElseThrow(() -> new IllegalArgumentException(
                            "Use one of " + String.join(", ", grades) + ", or AB."));
        }
        if (!text.matches("\\d{1,4}(\\.\\d{1,2})?")) {
            throw new IllegalArgumentException("Enter a number, or AB for absent.");
        }
        BigDecimal marks = new BigDecimal(text);
        if (marks.compareTo(max) > 0) {
            throw new IllegalArgumentException("More than the maximum of " + max.stripTrailingZeros().toPlainString() + ".");
        }
        BigDecimal step = halfMarks ? new BigDecimal("0.5") : BigDecimal.ONE;
        if (marks.remainder(step).signum() != 0) {
            throw new IllegalArgumentException(halfMarks ? "Only whole or half marks." : "Only whole marks.");
        }
        return new Value(marks, null, false);
    }
}
