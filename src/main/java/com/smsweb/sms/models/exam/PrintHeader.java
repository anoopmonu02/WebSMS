package com.smsweb.sms.models.exam;

import com.smsweb.sms.models.admin.School;
import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;

/** What one branch prints at the top of its reports. A blank field means "use the school record". */
@Getter
@Setter
@Entity
public class PrintHeader extends ExamEntity {
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "school_id", updatable = false)
    private School school;

    private String institutionName;
    private String institutionNameLocal;
    private String subLine;
    private String subLineLocal;
    private String address;
    private String addressLocal;
    private String phone;
    private String email;
    private String website;
    private String logoFile;
    private String stampFile;
    /** Which language the exam report header prints in: "LOCAL", or null / "EN" for English. */
    @Column(length = 5)
    private String reportLanguage;
}
