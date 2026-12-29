package com.smsweb.sms.services.exam;

/** Small checks shared by the Examination master services. */
final class ExamText {
    private ExamText() {
    }

    static String required(String value, String field, int max) {
        String text = optional(value, field, max);
        if (text == null) {
            throw new IllegalArgumentException(field + " is required.");
        }
        return text;
    }

    static String optional(String value, String field, int max) {
        if (value == null || value.isBlank()) {
            return null;
        }
        String text = value.trim();
        if (text.length() > max) {
            throw new IllegalArgumentException(field + " should not exceed " + max + " characters.");
        }
        return text;
    }

    /** "Grade 9" for a numbered grade, the name itself for Nursery, KG and the like. */
    static String classLabel(String gradeName) {
        return gradeName != null && !gradeName.isEmpty() && Character.isDigit(gradeName.charAt(0))
                ? "Grade " + gradeName : gradeName;
    }
}
