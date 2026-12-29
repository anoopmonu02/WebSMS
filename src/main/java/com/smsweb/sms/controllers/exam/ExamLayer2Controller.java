package com.smsweb.sms.controllers.exam;

import com.smsweb.sms.config.permission.CheckAccess;
import com.smsweb.sms.controllers.BaseController;
import com.smsweb.sms.models.admin.AcademicYear;
import com.smsweb.sms.models.admin.ExamDetails;
import com.smsweb.sms.models.admin.School;
import com.smsweb.sms.models.exam.ScaleType;
import com.smsweb.sms.models.permission.AccessType;
import com.smsweb.sms.repositories.exam.ExamPartRepository;
import com.smsweb.sms.repositories.exam.ExamWingRepository;
import com.smsweb.sms.repositories.exam.SubjectRepository;
import com.smsweb.sms.services.exam.*;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;

import java.util.*;
import java.util.function.Supplier;

/** Examination menu: Grade Exam Setup and Timetable. Branch and session come from the login. */
@Controller
@RequestMapping("/exam")
@PreAuthorize("hasAnyRole('ROLE_ADMIN','ROLE_SUPERADMIN','ROLE_STAFF')")
public class ExamLayer2Controller extends BaseController {
    private static final Logger log = LoggerFactory.getLogger(ExamLayer2Controller.class);
    private static final String NO_BRANCH = "Your login is not linked to a branch and session.";

    private final ExamLookup lookup;
    private final ClassSetupService setupService;
    private final TimetableService timetableService;
    private final SubjectRepository subjects;
    private final ExamPartRepository parts;
    private final GradeScaleService scales;
    private final ExamWingRepository wings;

    public ExamLayer2Controller(ExamLookup lookup, ClassSetupService setupService, TimetableService timetableService,
                                SubjectRepository subjects, ExamPartRepository parts, GradeScaleService scales,
                                ExamWingRepository wings) {
        this.lookup = lookup;
        this.setupService = setupService;
        this.timetableService = timetableService;
        this.subjects = subjects;
        this.parts = parts;
        this.scales = scales;
        this.wings = wings;
    }

    /* ── Pages ───────────────────────────────────────────────────────────── */

    @CheckAccess(screen = "EXAM_CLASS_SETUP", type = AccessType.VIEW)
    @GetMapping("/setup")
    public String setupPage(@RequestParam(required = false) Long exam, @RequestParam(required = false) Long grade,
                            @RequestParam(required = false) Long medium, Model model) {
        School school = (School) model.getAttribute("school");
        selectors(model, school, exam, grade, medium);
        model.addAttribute("saved", school == null ? List.of() : setupService.saved(school.getId()));
        return "exam/class-setup";
    }

    @CheckAccess(screen = "EXAM_TIMETABLE", type = AccessType.VIEW)
    @GetMapping("/timetable")
    public String timetablePage(@RequestParam(required = false) Long exam, @RequestParam(required = false) Long grade,
                                @RequestParam(required = false) Long medium, Model model) {
        selectors(model, (School) model.getAttribute("school"), exam, grade, medium);
        return "exam/timetable";
    }

    private void selectors(Model model, School school, Long exam, Long grade, Long medium) {
        AcademicYear year = (AcademicYear) model.getAttribute("academicYear");
        boolean ready = school != null && year != null;
        model.addAttribute("hasBranch", ready);
        model.addAttribute("exams", ready ? lookup.exams(school.getId(), year.getId()) : List.of());
        model.addAttribute("grades", lookup.grades());
        model.addAttribute("mediums", lookup.mediums());
        model.addAttribute("examId", exam);
        model.addAttribute("gradeId", grade);
        model.addAttribute("mediumId", medium);
    }

    /* ── Class setup data ────────────────────────────────────────────────── */

    private record Item(Long id, String name, String type, boolean active) {
    }

    @CheckAccess(screen = "EXAM_CLASS_SETUP", type = AccessType.VIEW)
    @GetMapping("/setup/data")
    @ResponseBody
    public ResponseEntity<Object> setupData(@RequestParam Long exam, @RequestParam Long grade,
                                            @RequestParam Long medium, Model model) {
        return answer(() -> {
            School school = school(model);
            ExamDetails details = exam(model, exam);
            var saved = setupService.find(details, grade, medium);
            Map<String, Object> out = new LinkedHashMap<>();
            out.put("saved", saved.isPresent());
            out.put("setup", saved.orElseGet(() -> setupService.blank(school.getId(), grade)));
            out.put("subjects", subjects.findAllByOrderBySortOrderAscSubjectNameAsc().stream()
                    .map(s -> new Item(s.getId(), s.getSubjectName(), s.getResultType().name(), s.isActive())).toList());
            out.put("parts", parts.findAllByOrderBySortOrderAscPartNameAsc().stream()
                    .map(p -> new Item(p.getId(), p.getPartName(), null, p.isActive())).toList());
            out.put("scales", scales.getAll(school).stream()
                    .map(s -> new Item(s.getId(), s.getScaleName(),
                            s.getScaleType() == ScaleType.GRADE ? "GRADE" : "DIVISION", s.isActive())).toList());
            out.put("sources", setupService.saved(school.getId()));
            return out;
        });
    }

    @CheckAccess(screen = "EXAM_CLASS_SETUP", type = AccessType.VIEW)
    @GetMapping("/setup/copy/{schemeId}")
    @ResponseBody
    public ResponseEntity<Object> copySource(@PathVariable Long schemeId, Model model) {
        return answer(() -> setupService.copySource(schemeId, school(model).getId()));
    }

    @CheckAccess(screen = "EXAM_CLASS_SETUP", type = AccessType.EDIT)
    @PostMapping("/setup/save")
    @ResponseBody
    public ResponseEntity<Object> saveSetup(@RequestParam Long exam, @RequestParam Long grade,
                                            @RequestParam Long medium, @RequestBody SetupData data, Model model) {
        return answer(() -> {
            setupService.save(exam(model, exam), grade, medium, data);
            return Map.of("message", "Grade setup saved.");
        });
    }

    @CheckAccess(screen = "EXAM_CLASS_SETUP", type = AccessType.DELETE)
    @PostMapping("/setup/delete")
    @ResponseBody
    public ResponseEntity<Object> deleteSetup(@RequestParam Long exam, @RequestParam Long grade,
                                              @RequestParam Long medium, Model model) {
        return answer(() -> {
            setupService.delete(exam(model, exam), grade, medium);
            return Map.of("message", "Grade setup deleted.");
        });
    }

    /* ── Timetable data ──────────────────────────────────────────────────── */

    private record WingItem(String name, List<Long> gradeIds) {
    }

    @CheckAccess(screen = "EXAM_TIMETABLE", type = AccessType.VIEW)
    @GetMapping("/timetable/data")
    @ResponseBody
    public ResponseEntity<Object> timetableData(@RequestParam Long exam, @RequestParam Long grade,
                                                @RequestParam Long medium, Model model) {
        return answer(() -> {
            School school = school(model);
            ExamDetails details = exam(model, exam);
            Map<String, Object> out = new LinkedHashMap<>();
            out.put("rows", timetableService.rows(details, grade, medium));
            out.put("subjects", subjects.findAllByOrderBySortOrderAscSubjectNameAsc().stream()
                    .map(s -> new Item(s.getId(), s.getSubjectName(), s.getResultType().name(), s.isActive())).toList());
            out.put("classes", lookup.grades().stream()
                    .map(g -> new Item(g.getId(), g.getGradeName(), null, true)).toList());
            out.put("filled", timetableService.classesWithTimetable(details, medium));
            out.put("wings", wings.findDistinctBySchool_IdOrderBySortOrderAscWingNameAsc(school.getId()).stream()
                    .filter(w -> w.isActive() && !w.getClasses().isEmpty())
                    .map(w -> new WingItem(w.getWingName(),
                            w.getClasses().stream().map(c -> c.getGrade().getId()).toList()))
                    .toList());
            return out;
        });
    }

    @CheckAccess(screen = "EXAM_TIMETABLE", type = AccessType.EDIT)
    @PostMapping("/timetable/save")
    @ResponseBody
    public ResponseEntity<Object> saveTimetable(@RequestParam Long exam, @RequestParam Long grade,
                                                @RequestParam Long medium, @RequestBody TimetableData data,
                                                Model model) {
        return answer(() -> Map.of("message", timetableService.save(exam(model, exam), grade, medium, data)));
    }

    /* ── Helpers ─────────────────────────────────────────────────────────── */

    private School school(Model model) {
        School school = (School) model.getAttribute("school");
        if (school == null) {
            throw new IllegalArgumentException(NO_BRANCH);
        }
        return school;
    }

    private ExamDetails exam(Model model, Long examId) {
        AcademicYear year = (AcademicYear) model.getAttribute("academicYear");
        if (year == null) {
            throw new IllegalArgumentException(NO_BRANCH);
        }
        return lookup.exam(examId, school(model).getId(), year.getId());
    }

    private static ResponseEntity<Object> answer(Supplier<Object> action) {
        try {
            return ResponseEntity.ok(action.get());
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
        } catch (DataIntegrityViolationException e) {
            log.warn("Examination data conflict", e);
            return ResponseEntity.badRequest().body(Map.of("error",
                    "This could not be saved because it clashes with data already stored. Reload and try again."));
        } catch (Exception e) {
            log.error("Examination setup action failed", e);
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                    .body(Map.of("error", "Something went wrong. Please try again."));
        }
    }
}
