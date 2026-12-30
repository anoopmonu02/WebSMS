package com.smsweb.sms.controllers.exam;

import com.smsweb.sms.config.permission.CheckAccess;
import com.smsweb.sms.controllers.BaseController;
import com.smsweb.sms.models.admin.AcademicYear;
import com.smsweb.sms.models.admin.School;
import com.smsweb.sms.models.permission.AccessType;
import com.smsweb.sms.models.student.AcademicStudent;
import com.smsweb.sms.services.exam.*;
import com.smsweb.sms.services.mobile.PushNotificationService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;
import java.util.function.Supplier;

/** Examination menu: Result Processing. Branch and session come from the login. */
@Controller
@RequestMapping("/exam/results")
@PreAuthorize("hasAnyRole('ROLE_ADMIN','ROLE_SUPERADMIN','ROLE_STAFF')")
public class ExamResultController extends BaseController {
    private static final Logger log = LoggerFactory.getLogger(ExamResultController.class);

    private final ExamLookup lookup;
    private final ExamResultService results;

    private final PushNotificationService push;

    public ExamResultController(ExamLookup lookup, ExamResultService results, PushNotificationService push) {
        this.lookup = lookup;
        this.results = results;
        this.push = push;
    }

    @CheckAccess(screen = "EXAM_RESULTS", type = AccessType.VIEW)
    @GetMapping
    public String page(@RequestParam(required = false) Long exam, @RequestParam(required = false) Long medium,
                       @RequestParam(required = false) Long grade, Model model) {
        School school = (School) model.getAttribute("school");
        AcademicYear year = (AcademicYear) model.getAttribute("academicYear");
        boolean ready = school != null && year != null;
        model.addAttribute("page", "datatable");
        model.addAttribute("hasBranch", ready);
        model.addAttribute("exams", ready ? lookup.exams(school.getId(), year.getId()) : java.util.List.of());
        model.addAttribute("grades", lookup.grades());
        model.addAttribute("mediums", lookup.mediums());
        model.addAttribute("examId", exam);
        model.addAttribute("gradeId", grade);
        model.addAttribute("mediumId", medium);
        return "exam/results";
    }

    @CheckAccess(screen = "EXAM_RESULTS", type = AccessType.VIEW)
    @GetMapping("/data")
    @ResponseBody
    public ResponseEntity<Object> data(@RequestParam Long exam, @RequestParam Long grade, @RequestParam Long medium,
                                       Model model) {
        return answer(() -> results.page(scope(model, exam, grade, medium)));
    }

    @CheckAccess(screen = "EXAM_RESULTS", type = AccessType.EDIT)
    @PostMapping("/process")
    @ResponseBody
    public ResponseEntity<Object> process(@RequestParam Long exam, @RequestParam Long grade, @RequestParam Long medium,
                                          Authentication login, Model model) {
        return answer(() -> {
            int count = results.process(scope(model, exam, grade, medium), login.getName());
            return Map.of("message", "Results processed for " + count + " student(s).");
        });
    }

    @PreAuthorize("hasAnyRole('ROLE_ADMIN','ROLE_SUPERADMIN')")
    @CheckAccess(screen = "EXAM_RESULTS", type = AccessType.EDIT)
    @PostMapping("/publish")
    @ResponseBody
    public ResponseEntity<Object> publish(@RequestParam Long exam, @RequestParam Long grade, @RequestParam Long medium,
                                          Authentication login, Model model) {
        return answer(() -> {
            ExamMarkService.Scope scope = scope(model, exam, grade, medium);
            /* Sent after the publish is committed; a failed push never undoes it. */
            List<AcademicStudent> students = results.publish(scope, login.getName());
            if (!students.isEmpty()) {
                push.sendToStudents(students, "Result Declared",
                        "Your " + scope.exam().getExamination().getExaminationName() + " result has been declared.",
                        PushNotificationService.TYPE_RESULT);
            }
            return Map.of("message", "Results are now visible in the parent app.");
        });
    }

    @PreAuthorize("hasAnyRole('ROLE_ADMIN','ROLE_SUPERADMIN')")
    @CheckAccess(screen = "EXAM_RESULTS", type = AccessType.EDIT)
    @PostMapping("/unpublish")
    @ResponseBody
    public ResponseEntity<Object> unpublish(@RequestParam Long exam, @RequestParam Long grade, @RequestParam Long medium,
                                            Model model) {
        return answer(() -> {
            results.unpublish(scope(model, exam, grade, medium));
            return Map.of("message", "Results are hidden from the parent app.");
        });
    }

    private ExamMarkService.Scope scope(Model model, Long exam, Long grade, Long medium) {
        School school = (School) model.getAttribute("school");
        AcademicYear year = (AcademicYear) model.getAttribute("academicYear");
        if (school == null || year == null) {
            throw new IllegalArgumentException("Your login is not linked to a branch and session.");
        }
        return new ExamMarkService.Scope(school, year, lookup.exam(exam, school.getId(), year.getId()), grade, medium);
    }

    private static ResponseEntity<Object> answer(Supplier<Object> work) {
        try {
            return ResponseEntity.ok(work.get());
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
        } catch (OptimisticLockingFailureException | DataIntegrityViolationException e) {
            log.warn("Exam results could not be saved", e);
            return ResponseEntity.badRequest().body(Map.of("error", "Someone else processed these results. Reload the page."));
        }
    }
}
