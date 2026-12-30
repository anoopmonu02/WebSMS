package com.smsweb.sms.controllers.exam;

import com.smsweb.sms.config.permission.CheckAccess;
import com.smsweb.sms.controllers.BaseController;
import com.smsweb.sms.models.admin.AcademicYear;
import com.smsweb.sms.models.admin.ExamDetails;
import com.smsweb.sms.models.admin.School;
import com.smsweb.sms.models.permission.AccessType;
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

import java.util.List;
import java.util.Map;
import java.util.function.Supplier;

/** Examination menu: Optional Subject Choice and Roll Numbers & Eligibility. */
@Controller
@RequestMapping("/exam")
@PreAuthorize("hasAnyRole('ROLE_ADMIN','ROLE_SUPERADMIN','ROLE_STAFF')")
public class ExamLayer3Controller extends BaseController {
    private static final Logger log = LoggerFactory.getLogger(ExamLayer3Controller.class);
    private static final String NO_BRANCH = "Your login is not linked to a branch and session.";

    private final ExamLookup lookup;
    private final SubjectChoiceService choiceService;
    private final RollNumberService rollService;
    private final ExamFeeDueService feeDues;
    private final PrintHeaderService printHeaders;

    public ExamLayer3Controller(ExamLookup lookup, SubjectChoiceService choiceService, RollNumberService rollService,
                                ExamFeeDueService feeDues, PrintHeaderService printHeaders) {
        this.lookup = lookup;
        this.choiceService = choiceService;
        this.rollService = rollService;
        this.feeDues = feeDues;
        this.printHeaders = printHeaders;
    }

    /* ── Optional subject choice ─────────────────────────────────────────── */

    @CheckAccess(screen = "EXAM_SUBJECT_CHOICE", type = AccessType.VIEW)
    @GetMapping("/choices")
    public String choicesPage(@RequestParam(required = false) Long medium, @RequestParam(required = false) Long grade,
                              Model model) {
        selectors(model, null, grade, medium);
        return "exam/subject-choice";
    }

    @CheckAccess(screen = "EXAM_SUBJECT_CHOICE", type = AccessType.VIEW)
    @GetMapping("/choices/data")
    @ResponseBody
    public ResponseEntity<Object> choicesData(@RequestParam Long grade, @RequestParam Long medium, Model model) {
        return answer(() -> choiceService.screen(school(model), year(model), grade, medium));
    }

    @CheckAccess(screen = "EXAM_SUBJECT_CHOICE", type = AccessType.EDIT)
    @PostMapping("/choices/save")
    @ResponseBody
    public ResponseEntity<Object> saveChoices(@RequestParam Long grade, @RequestParam Long medium,
                                              @RequestBody SubjectChoiceService.Choices data, Model model) {
        return answer(() -> {
            choiceService.save(school(model), year(model), grade, medium, data);
            return Map.of("message", "Subject choices saved.");
        });
    }

    /* ── Roll numbers and eligibility ────────────────────────────────────── */

    @CheckAccess(screen = "EXAM_ROLL_NUMBERS", type = AccessType.VIEW)
    @GetMapping("/rolls")
    public String rollsPage(@RequestParam(required = false) Long exam, @RequestParam(required = false) Long medium,
                            @RequestParam(required = false) Long grade, Model model) {
        selectors(model, exam, grade, medium);
        model.addAttribute("page", "datatable");
        return "exam/roll-numbers";
    }

    @CheckAccess(screen = "EXAM_ROLL_NUMBERS", type = AccessType.VIEW)
    @GetMapping("/rolls/data")
    @ResponseBody
    public ResponseEntity<Object> rolls(@RequestParam Long exam, @RequestParam Long grade, @RequestParam Long medium,
                                        Model model) {
        return answer(() -> rollService.screen(school(model), year(model), exam(model, exam), grade, medium));
    }

    @CheckAccess(screen = "EXAM_ROLL_NUMBERS", type = AccessType.VIEW)
    @GetMapping("/rolls/dues")
    @ResponseBody
    public ResponseEntity<Object> dues(@RequestParam Long grade, @RequestParam Long medium,
                                       @RequestParam(required = false) Long month, Model model) {
        return answer(() -> feeDues.dues(school(model), year(model), grade, medium, month));
    }

    @CheckAccess(screen = "EXAM_ROLL_NUMBERS", type = AccessType.EDIT)
    @PostMapping("/rolls/generate")
    @ResponseBody
    public ResponseEntity<Object> generate(@RequestParam Long exam, @RequestParam Long grade,
                                           @RequestParam Long medium, Model model) {
        return answer(() -> {
            int count = rollService.generate(school(model), year(model), exam(model, exam), grade, medium);
            return Map.of("message", "Roll numbers given to " + count + " students.");
        });
    }

    @CheckAccess(screen = "EXAM_ROLL_NUMBERS", type = AccessType.EDIT)
    @PostMapping("/rolls/number-new")
    @ResponseBody
    public ResponseEntity<Object> numberNew(@RequestParam Long exam, @RequestParam Long grade,
                                            @RequestParam Long medium, Model model) {
        return answer(() -> {
            int count = rollService.numberNew(school(model), year(model), exam(model, exam), grade, medium);
            return Map.of("message", count == 0 ? "Everyone already has a roll number."
                    : "Roll numbers given to " + count + " new students.");
        });
    }

    @CheckAccess(screen = "EXAM_ROLL_NUMBERS", type = AccessType.EDIT)
    @PostMapping("/rolls/eligibility")
    @ResponseBody
    public ResponseEntity<Object> eligibility(@RequestParam Long exam, @RequestParam Long grade,
                                              @RequestParam Long medium,
                                              @RequestBody RollNumberService.Eligibilities data, Model model) {
        return answer(() -> {
            rollService.saveEligibility(school(model), year(model), exam(model, exam), grade, medium, data);
            return Map.of("message", "Eligibility saved.");
        });
    }

    @CheckAccess(screen = "EXAM_ROLL_NUMBERS", type = AccessType.VIEW)
    @GetMapping("/rolls/print")
    public String print(@RequestParam Long exam, @RequestParam Long grade, @RequestParam Long medium, Model model) {
        School school = school(model);
        ExamDetails details = exam(model, exam);
        model.addAttribute("headerView", printHeaders.view(school.getId(), false));
        model.addAttribute("examName", details.getExamination().getExaminationName());
        model.addAttribute("sessionName", details.getAcademicYear().getSessionFormat());
        model.addAttribute("gradeName", ExamLookup.gradeLabel(lookup.grade(grade)));
        model.addAttribute("mediumName", lookup.medium(medium).getMediumName());
        model.addAttribute("rows", rollService.screen(school, year(model), details, grade, medium).rows()
                .stream().filter(r -> !r.left()).toList());
        return "exam/roll-list-print";
    }

    /* ── Helpers ─────────────────────────────────────────────────────────── */

    private void selectors(Model model, Long exam, Long grade, Long medium) {
        School school = (School) model.getAttribute("school");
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

    private School school(Model model) {
        School school = (School) model.getAttribute("school");
        if (school == null) {
            throw new IllegalArgumentException(NO_BRANCH);
        }
        return school;
    }

    private AcademicYear year(Model model) {
        AcademicYear year = (AcademicYear) model.getAttribute("academicYear");
        if (year == null) {
            throw new IllegalArgumentException(NO_BRANCH);
        }
        return year;
    }

    private ExamDetails exam(Model model, Long examId) {
        return lookup.exam(examId, school(model).getId(), year(model).getId());
    }

    private static ResponseEntity<Object> answer(Supplier<Object> action) {
        try {
            return ResponseEntity.ok(action.get());
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
        } catch (DataIntegrityViolationException e) {
            log.warn("Examination data conflict", e);
            return ResponseEntity.badRequest().body(Map.of("error",
                    "This could not be saved because someone else changed the data. Reload and try again."));
        } catch (Exception e) {
            log.error("Examination student action failed", e);
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                    .body(Map.of("error", "Something went wrong. Please try again."));
        }
    }
}
