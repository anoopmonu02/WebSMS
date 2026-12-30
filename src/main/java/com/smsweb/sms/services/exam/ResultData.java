package com.smsweb.sms.services.exam;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

/** What the result processing screen receives. */
public final class ResultData {
    private ResultData() {
    }

    public record Paper(String label, BigDecimal obtained, BigDecimal max, boolean absent, boolean passed) {
    }

    public record Subject(Long classSubjectId, String name, boolean graded, boolean counted, BigDecimal obtained,
                          BigDecimal max, String grade, boolean absent, boolean passed, List<Paper> papers) {
    }

    /** result is PASS, FAIL or ABSENT; division and rank are null when they do not apply. */
    public record Student(Long studentId, Integer rollNo, String srNo, String name, String fatherName, Long sectionId,
                          String section, BigDecimal total, BigDecimal max, BigDecimal percent, String result,
                          String division, Integer rank, List<Subject> subjects) {
        Student withRank(Integer value) {
            return new Student(studentId, rollNo, srNo, name, fatherName, sectionId, section, total, max, percent,
                    result, division, value, subjects);
        }
    }

    public record Column(Long classSubjectId, String name, boolean graded, boolean counted) {
    }

    /**
     * blockers stop processing; outOfDate means marks or setup changed after the stored results were processed;
     * photos maps a student id to the photo file name; it is not part of the result itself.
     * notCounted is the number of students left out because they are not eligible or have left.
     */
    public record Page(boolean hasSetup, List<String> blockers, boolean processed, boolean outOfDate, String processedBy,
                       String processedAt, int notCounted, List<Column> columns, List<Student> students, Map<Long, String> photos,
                       String publishedBy, String publishedAt) {
    }
}
