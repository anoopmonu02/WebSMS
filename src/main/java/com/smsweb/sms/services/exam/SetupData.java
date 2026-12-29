package com.smsweb.sms.services.exam;

import java.math.BigDecimal;
import java.util.List;

/** A class exam setup as the screen sends and receives it. */
public record SetupData(Long gradeScaleId, Long divisionScaleId, BigDecimal passPercent, Integer rankTopN,
                        Integer rollNoStart, String rollNoOrder, List<Group> groups, List<SubjectRow> subjects) {

    /** key ties subjects to their group within one request; code is kept once saved. */
    public record Group(String key, String code, String name, Integer chooseCount) {
    }

    public record SubjectRow(Long subjectId, boolean optional, String groupKey, boolean countsInTotal,
                             boolean countsForResult, BigDecimal passMarks, String gradeEntry, Long gradeScaleId,
                             List<Part> parts) {
    }

    public record Part(Long partId, BigDecimal maxMarks, BigDecimal passMarks, String entryMode,
                       boolean allowHalfMarks, List<Component> components) {
    }

    public record Component(String label, BigDecimal maxMarks) {
    }
}
