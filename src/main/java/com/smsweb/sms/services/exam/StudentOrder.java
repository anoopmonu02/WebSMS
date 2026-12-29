package com.smsweb.sms.services.exam;

import com.smsweb.sms.models.exam.RollNoOrder;
import com.smsweb.sms.models.student.AcademicStudent;

import java.util.Comparator;

/** How students are listed and numbered: section by section, then S.R. No. or name. */
final class StudentOrder {
    private StudentOrder() {
    }

    static Comparator<AcademicStudent> by(RollNoOrder order) {
        Comparator<AcademicStudent> section = Comparator.comparing(StudentOrder::section, StudentOrder::natural);
        Comparator<AcademicStudent> name = Comparator.comparing(StudentOrder::name, String.CASE_INSENSITIVE_ORDER);
        Comparator<AcademicStudent> srNo = Comparator.comparing(a -> text(a.getClassSrNo()), StudentOrder::natural);
        Comparator<AcademicStudent> within = order == RollNoOrder.SECTION_NAME
                ? name.thenComparing(srNo) : srNo.thenComparing(name);
        return section.thenComparing(within).thenComparing(AcademicStudent::getId);
    }

    static String section(AcademicStudent a) {
        return a.getSection() == null ? "" : text(a.getSection().getSectionName());
    }

    static String name(AcademicStudent a) {
        return a.getStudent() == null ? "" : text(a.getStudent().getStudentName());
    }

    static String text(String value) {
        return value == null ? "" : value.trim();
    }

    /** "9" before "10", "A2" before "A10", and blanks at the end. */
    static int natural(String a, String b) {
        if (a.isEmpty() || b.isEmpty()) {
            return Boolean.compare(a.isEmpty(), b.isEmpty());
        }
        int i = 0, j = 0;
        while (i < a.length() && j < b.length()) {
            if (Character.isDigit(a.charAt(i)) && Character.isDigit(b.charAt(j))) {
                int x = i, y = j;
                while (i < a.length() && Character.isDigit(a.charAt(i))) i++;
                while (j < b.length() && Character.isDigit(b.charAt(j))) j++;
                int result = new java.math.BigInteger(a.substring(x, i)).compareTo(new java.math.BigInteger(b.substring(y, j)));
                if (result != 0) return result;
            } else {
                int result = Character.compare(Character.toLowerCase(a.charAt(i++)), Character.toLowerCase(b.charAt(j++)));
                if (result != 0) return result;
            }
        }
        return Integer.compare(a.length() - i, b.length() - j);
    }
}
