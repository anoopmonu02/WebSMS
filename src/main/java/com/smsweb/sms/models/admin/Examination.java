package com.smsweb.sms.models.admin;

import jakarta.persistence.*;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.util.UUID;

@Data
@Entity
public class Examination {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Column(updatable = false, nullable = false, unique = true)
    private UUID uuid;
    @PrePersist
    protected void onCreate() {
        if (uuid == null) {
            uuid = UUID.randomUUID();
        }
    }
    @NotNull(message = "Examination name should be available")
    @Column(unique = true)
    private String examinationName;

    @Column(columnDefinition = "TEXT")
    @Size(max = 500, message = "Remark should not exceed 500 characters")
    private String remarks;

    @Size(max = 100, message = "Local name should not exceed 100 characters")
    private String localName;

    @Enumerated(EnumType.STRING)
    @Column(columnDefinition = "varchar(20)")
    private com.smsweb.sms.models.exam.ExamType examType;
}
