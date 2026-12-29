package com.smsweb.sms.models.exam;

import com.smsweb.sms.models.admin.AcademicYear;
import com.smsweb.sms.models.student.AcademicStudent;
import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;

/** The optional subject a student takes in a session; every exam of the session uses it. */
@Getter
@Setter
@Entity
@Table(name = "student_subject_choice")
public class StudentSubjectChoice extends ExamEntity {
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "academic_student_id")
    private AcademicStudent student;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "academic_year_id")
    private AcademicYear academicYear;

    private String groupCode;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "subject_id")
    private Subject subject;
}
