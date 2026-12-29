package com.smsweb.sms.services.exam;

import java.util.List;

/** The timetable of one class as the screen sends it, plus other classes to give the same papers. */
public record TimetableData(List<Row> rows, List<Long> applyGradeIds) {
    public record Row(Long subjectId, String date, String startTime, String endTime, String remarks) {
    }
}
