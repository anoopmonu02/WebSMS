package com.smsweb.sms.repositories.admin;

import com.smsweb.sms.models.admin.Holiday;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDate;
import java.util.List;

public interface HolidayRepository extends JpaRepository<Holiday, Long> {

    List<Holiday> findAllByAcademicYear_IdAndSchool_IdOrderByIdAsc(Long academic_id, Long school_id);
    List<Holiday> findAllByAcademicYear_IdAndSchool_IdAndHolidayStartDateAfterOrderByIdAsc(Long academic_id, Long school_id, LocalDate date);

    /** Holidays of this school and session that cover the given date (a missing end date means a single day). */
    @Query("SELECT h FROM Holiday h WHERE h.academicYear.id = :academicId AND h.school.id = :schoolId " +
           "AND h.holidayStartDate <= :day AND COALESCE(h.holidayEndDate, h.holidayStartDate) >= :day " +
           "ORDER BY h.holidayStartDate, h.id")
    List<Holiday> findCovering(@Param("academicId") Long academicId, @Param("schoolId") Long schoolId,
                               @Param("day") LocalDate day);

    /** Holidays of this school and session that touch the given date range. */
    @Query("SELECT h FROM Holiday h WHERE h.academicYear.id = :academicId AND h.school.id = :schoolId " +
           "AND h.holidayStartDate <= :to AND COALESCE(h.holidayEndDate, h.holidayStartDate) >= :from " +
           "ORDER BY h.holidayStartDate, h.id")
    List<Holiday> findOverlapping(@Param("academicId") Long academicId, @Param("schoolId") Long schoolId,
                                  @Param("from") LocalDate from, @Param("to") LocalDate to);
}
