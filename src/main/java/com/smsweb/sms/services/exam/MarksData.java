package com.smsweb.sms.services.exam;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

/** What the marks entry screen sends and receives. */
public final class MarksData {
    private MarksData() {
    }

    public record Section(Long id, String name) {
    }

    /** status is EMPTY, DRAFT or SUBMITTED; done counts students with every cell filled. */
    public record Cell(Long sectionId, String status, int done, int students) {
    }

    public record SubjectLine(Long id, String name, boolean optional, List<Cell> cells) {
    }

    public record Overview(boolean hasSetup, List<Section> sections, List<SubjectLine> subjects, int withoutRollNo) {
    }

    /** grades is null for marks. Columns with the same paper belong to one paper. */
    public record Column(String key, String paper, String label, BigDecimal max, boolean halfMarks,
                         List<String> grades) {
    }

    public record Row(Long studentId, Integer rollNo, String srNo, String name, String fatherName, boolean required,
                      String flag, Map<String, String> values, String photo) {
    }

    public record Sheet(Long classSubjectId, Long sectionId, Long subjectId, String subject, String section, String status,
                        String submittedBy, String submittedAt, long version, boolean started, boolean canUnlock,
                        int withoutChoice, List<Column> columns, List<Row> rows) {
    }

    public record SaveRow(Long studentId, Map<String, String> values) {
    }

    public record Save(long version, String reason, boolean fromExcel, List<SaveRow> rows) {
    }

    public record Submit(long version) {
    }

    public record Unlock(String reason) {
    }

    public record History(String when, String who, String student, String item, String from, String to,
                          String reason, String source) {
    }

    public record Upload(List<SaveRow> rows, List<String> problems) {
    }
}
