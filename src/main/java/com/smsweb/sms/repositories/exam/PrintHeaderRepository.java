package com.smsweb.sms.repositories.exam;

import com.smsweb.sms.models.exam.PrintHeader;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface PrintHeaderRepository extends JpaRepository<PrintHeader, Long> {
    Optional<PrintHeader> findBySchool_Id(Long schoolId);
}
