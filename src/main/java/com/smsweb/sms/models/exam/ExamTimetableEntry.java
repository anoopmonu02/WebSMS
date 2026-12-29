package com.smsweb.sms.models.exam;

import com.smsweb.sms.models.admin.ExamDetails;
import com.smsweb.sms.models.universal.Grade;
import com.smsweb.sms.models.universal.Medium;
import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;

import java.time.LocalDate;
import java.time.LocalTime;

/** One paper in the exam timetable of a class. */
@Getter
@Setter
@Entity
@Table(name = "exam_timetable")
public class ExamTimetableEntry extends ExamEntity {
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "exam_details_id")
    private ExamDetails examDetails;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "grade_id")
    private Grade grade;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "medium_id")
    private Medium medium;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "subject_id")
    private Subject subject;

    private LocalDate examDate;
    private LocalTime startTime;
    private LocalTime endTime;
    private String remarks;
}
