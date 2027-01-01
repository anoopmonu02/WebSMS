package com.smsweb.sms.services.admin;

import com.smsweb.sms.exceptions.ObjectNotSaveException;
import com.smsweb.sms.exceptions.UniqueConstraintsException;
import com.smsweb.sms.models.admin.Holiday;
import com.smsweb.sms.repositories.admin.HolidayRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
@Service
public class HolidayService {
    private static final Logger log = LoggerFactory.getLogger(HolidayService.class);


    private final HolidayRepository holidayRepository;

    @Autowired
    public HolidayService(HolidayRepository holidayRepository){

        this.holidayRepository = holidayRepository;
    }

    public List<Holiday> getAllHoliday(Long academic_year, Long school_id){
        log.info("Inside getAllHoliday");
        return holidayRepository.findAllByAcademicYear_IdAndSchool_IdOrderByIdAsc(academic_year, school_id);
    }

    public List<Holiday> getAllHolidayStartsFromToday(Long academic_year, Long school_id){
        log.info("Inside getAllHolidayStartsFromToday");
        // IST-anchored, same convention as the birthday queries — holidayStartDate is a
        // plain calendar date now, so "today" should be computed the same way rather than
        // relying on the JVM's default zone.
        LocalDate today = LocalDate.now(ZoneId.of("Asia/Kolkata"));
        return holidayRepository.findAllByAcademicYear_IdAndSchool_IdAndHolidayStartDateAfterOrderByIdAsc(academic_year, school_id, today);
    }

    /**
     * Why attendance can't be recorded on this date: it is a Sunday or falls in a holiday of this school
     * and session. Empty for a working day. The text is ready to show to the user.
     */
    public Optional<String> attendanceBlockedReason(Long academic_year, Long school_id, LocalDate date){
        String day = date.format(DateTimeFormatter.ofPattern("dd MMM yyyy", Locale.ENGLISH));
        if (date.getDayOfWeek() == DayOfWeek.SUNDAY) {
            return Optional.of(day + " is a Sunday. Attendance can't be saved.");
        }
        return holidayRepository.findCovering(academic_year, school_id, date).stream()
                .findFirst()
                .map(h -> day + " is a holiday (" + h.getHolidayName() + "). Attendance can't be saved.");
    }

    /** Holiday name for every holiday date from {@code from} to {@code to}, both included, in date order. */
    public Map<LocalDate, String> holidayDates(Long academic_year, Long school_id, LocalDate from, LocalDate to){
        Map<LocalDate, String> dates = new TreeMap<>();
        for (Holiday h : holidayRepository.findOverlapping(academic_year, school_id, from, to)) {
            LocalDate start = h.getHolidayStartDate();
            LocalDate end = h.getHolidayEndDate() != null ? h.getHolidayEndDate() : start;
            LocalDate last = end.isAfter(to) ? to : end;
            for (LocalDate day = start.isBefore(from) ? from : start; !day.isAfter(last); day = day.plusDays(1)) {
                dates.merge(day, h.getHolidayName(), (first, next) -> first + ", " + next);
            }
        }
        return dates;
    }

    public Holiday save(Holiday holiday){
        log.info("Inside save");
        try{
            return holidayRepository.save(holiday);
        }catch(DataIntegrityViolationException de){
            throw new UniqueConstraintsException("Holiday already saved ",de);
        }catch(Exception e){
            throw new ObjectNotSaveException("Unable to save holiday", e);
        }
    }

    public String delete(Long id){
        log.info("Inside delete");
        try{
            holidayRepository.deleteById(id);
        }catch(Exception e){
            throw new RuntimeException("Error in deletion "+e.getLocalizedMessage());
        }
        return "success";
    }
}
