package com.smsweb.sms.services.exam;

import com.smsweb.sms.models.admin.School;
import com.smsweb.sms.models.exam.ExamWing;
import com.smsweb.sms.models.exam.ExamWingGrade;
import com.smsweb.sms.models.exam.RollNoOrder;
import com.smsweb.sms.models.universal.Grade;
import com.smsweb.sms.repositories.exam.ExamWingRepository;
import com.smsweb.sms.services.universal.GradeService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.*;

@Service
public class ExamWingService {
    private final ExamWingRepository repository;
    private final GradeService gradeService;

    public ExamWingService(ExamWingRepository repository, GradeService gradeService) {
        this.repository = repository;
        this.gradeService = gradeService;
    }

    public List<ExamWing> getAll(School school) {
        return repository.findDistinctBySchool_IdOrderBySortOrderAscWingNameAsc(school.getId());
    }

    public ExamWing get(Long id, School school) {
        return repository.findByIdAndSchool_Id(id, school.getId())
                .orElseThrow(() -> new IllegalArgumentException("Wing not found."));
    }

    /** Creates a wing when id is null, otherwise updates it. A class can be in only one wing. */
    @Transactional
    public ExamWing save(Long id, String name, String localName, int sortOrder, RollNoOrder rollNoOrder,
                         Collection<Long> gradeIds, School school) {
        String wingName = ExamText.required(name, "Wing name", 100);
        Set<Long> wanted = gradeIds == null ? new LinkedHashSet<>() : new LinkedHashSet<>(gradeIds);

        for (ExamWing other : getAll(school)) {
            if (other.getId().equals(id)) {
                continue;
            }
            for (ExamWingGrade link : other.getClasses()) {
                if (wanted.contains(link.getGrade().getId())) {
                    throw new IllegalArgumentException("Grade " + link.getGrade().getGradeName()
                            + " is already in the wing " + other.getWingName() + ".");
                }
            }
        }

        ExamWing wing = id == null ? new ExamWing() : get(id, school);
        if (id == null) {
            wing.setSchool(school);
        }
        wing.setWingName(wingName);
        wing.setLocalName(ExamText.optional(localName, "Local name", 100));
        wing.setSortOrder(sortOrder);
        wing.setRollNoOrder(rollNoOrder == null ? RollNoOrder.SECTION_SR_NO : rollNoOrder);
        wing.setActive(true); // no status on screen, so a saved row is always usable

        // Keep existing links: removing and re-adding the same class would break the unique key.
        wing.getClasses().removeIf(link -> !wanted.contains(link.getGrade().getId()));
        wing.getClasses().forEach(link -> wanted.remove(link.getGrade().getId()));
        if (!wanted.isEmpty()) {
            Map<Long, Grade> grades = new HashMap<>();
            gradeService.getAllGrades().forEach(g -> grades.put(g.getId(), g));
            for (Long gradeId : wanted) {
                Grade grade = grades.get(gradeId);
                if (grade == null) {
                    throw new IllegalArgumentException("Grade not found.");
                }
                ExamWingGrade link = new ExamWingGrade();
                link.setExamWing(wing);
                link.setSchool(school);
                link.setGrade(grade);
                wing.getClasses().add(link);
            }
        }
        return repository.saveAndFlush(wing);
    }

    @Transactional
    public void delete(Long id, School school) {
        repository.delete(get(id, school));
        repository.flush();
    }
}
