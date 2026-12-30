package com.smsweb.sms.controllers.exam;

import com.smsweb.sms.config.permission.CheckAccess;
import com.smsweb.sms.controllers.BaseController;
import com.smsweb.sms.models.admin.AcademicYear;
import com.smsweb.sms.models.admin.School;
import com.smsweb.sms.models.permission.AccessType;
import com.smsweb.sms.services.exam.*;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.http.*;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.util.Map;
import java.util.function.Supplier;

/** Examination menu: Marks Entry. Branch and session come from the login. */
@Controller
@RequestMapping("/exam/marks")
@PreAuthorize("hasAnyRole('ROLE_ADMIN','ROLE_SUPERADMIN','ROLE_STAFF')")
public class ExamMarkController extends BaseController {
    private static final Logger log = LoggerFactory.getLogger(ExamMarkController.class);
    private static final long MAX_UPLOAD = 2 * 1024 * 1024;

    private final ExamLookup lookup;
    private final ExamMarkService marks;

    public ExamMarkController(ExamLookup lookup, ExamMarkService marks) {
        this.lookup = lookup;
        this.marks = marks;
    }

    @CheckAccess(screen = "EXAM_MARKS", type = AccessType.VIEW)
    @GetMapping
    public String page(@RequestParam(required = false) Long exam, @RequestParam(required = false) Long medium,
                       @RequestParam(required = false) Long grade, Model model) {
        School school = (School) model.getAttribute("school");
        AcademicYear year = (AcademicYear) model.getAttribute("academicYear");
        boolean ready = school != null && year != null;
        model.addAttribute("hasBranch", ready);
        model.addAttribute("exams", ready ? lookup.exams(school.getId(), year.getId()) : java.util.List.of());
        model.addAttribute("grades", lookup.grades());
        model.addAttribute("mediums", lookup.mediums());
        model.addAttribute("examId", exam);
        model.addAttribute("gradeId", grade);
        model.addAttribute("mediumId", medium);
        model.addAttribute("page", "datatable");
        return "exam/marks";
    }

    @CheckAccess(screen = "EXAM_MARKS", type = AccessType.VIEW)
    @GetMapping("/overview")
    @ResponseBody
    public ResponseEntity<Object> overview(@RequestParam Long exam, @RequestParam Long grade,
                                           @RequestParam Long medium, Model model) {
        return answer(() -> marks.overview(scope(model, exam, grade, medium)));
    }

    @CheckAccess(screen = "EXAM_MARKS", type = AccessType.VIEW)
    @GetMapping("/sheet")
    @ResponseBody
    public ResponseEntity<Object> sheet(@RequestParam Long exam, @RequestParam Long grade, @RequestParam Long medium,
                                        @RequestParam Long subject, @RequestParam Long section,
                                        Authentication login, Model model) {
        return answer(() -> marks.sheet(scope(model, exam, grade, medium), subject, section, admin(login)));
    }

    @CheckAccess(screen = "EXAM_MARKS", type = AccessType.EDIT)
    @PostMapping("/save")
    @ResponseBody
    public ResponseEntity<Object> save(@RequestParam Long exam, @RequestParam Long grade, @RequestParam Long medium,
                                       @RequestParam Long subject, @RequestParam Long section,
                                       @RequestBody MarksData.Save data, Authentication login, Model model) {
        return answer(() -> {
            int count = marks.save(scope(model, exam, grade, medium), subject, section, data, login.getName());
            return Map.of("message", count == 0 ? "Nothing had changed." : "Marks saved.");
        });
    }

    @CheckAccess(screen = "EXAM_MARKS", type = AccessType.EDIT)
    @PostMapping("/submit")
    @ResponseBody
    public ResponseEntity<Object> submit(@RequestParam Long exam, @RequestParam Long grade, @RequestParam Long medium,
                                         @RequestParam Long subject, @RequestParam Long section,
                                         @RequestBody MarksData.Submit data, Authentication login, Model model) {
        return answer(() -> {
            marks.submit(scope(model, exam, grade, medium), subject, section, data.version(), login.getName());
            return Map.of("message", "Marks submitted and locked.");
        });
    }

    @PreAuthorize("hasAnyRole('ROLE_ADMIN','ROLE_SUPERADMIN')")
    @CheckAccess(screen = "EXAM_MARKS", type = AccessType.EDIT)
    @PostMapping("/unlock")
    @ResponseBody
    public ResponseEntity<Object> unlock(@RequestParam Long exam, @RequestParam Long grade, @RequestParam Long medium,
                                         @RequestParam Long subject, @RequestParam Long section,
                                         @RequestBody MarksData.Unlock data, Authentication login, Model model) {
        return answer(() -> {
            marks.unlock(scope(model, exam, grade, medium), subject, section, data.reason(), login.getName());
            return Map.of("message", "Marks unlocked.");
        });
    }

    @CheckAccess(screen = "EXAM_MARKS", type = AccessType.VIEW)
    @GetMapping("/history")
    @ResponseBody
    public ResponseEntity<Object> history(@RequestParam Long exam, @RequestParam Long grade, @RequestParam Long medium,
                                          @RequestParam Long subject, @RequestParam Long section, Model model) {
        return answer(() -> marks.history(scope(model, exam, grade, medium), subject, section));
    }

    @CheckAccess(screen = "EXAM_MARKS", type = AccessType.VIEW)
    @GetMapping("/excel")
    @ResponseBody
    public ResponseEntity<byte[]> excel(@RequestParam Long exam, @RequestParam Long grade, @RequestParam Long medium,
                                        @RequestParam Long subject, @RequestParam Long section, Model model) {
        ExamMarkService.Scope scope;
        MarksData.Sheet sheet;
        try {
            scope = scope(model, exam, grade, medium);
            sheet = marks.sheet(scope, subject, section, false);
        } catch (IllegalArgumentException e) {
            return ResponseEntity.notFound().build();
        }
        String title = scope.exam().getExamination().getExaminationName() + " - "
                + ExamLookup.gradeLabel(lookup.grade(grade)) + " " + sheet.section() + " - " + sheet.subject();
        /* Plain characters only: names are typed by users and end up in a response header. */
        String name = ("marks " + lookup.grade(grade).getGradeName() + " " + sheet.section() + " " + sheet.subject())
                .replaceAll("[^A-Za-z0-9]+", "-") + ".xlsx";
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"" + name + "\"")
                .contentType(MediaType.parseMediaType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"))
                .body(MarkWorkbook.write(sheet, title));
    }

    /** Reads a filled file back to the screen. Nothing is saved here. */
    @CheckAccess(screen = "EXAM_MARKS", type = AccessType.EDIT)
    @PostMapping("/excel")
    @ResponseBody
    public ResponseEntity<Object> upload(@RequestParam Long exam, @RequestParam Long grade, @RequestParam Long medium,
                                         @RequestParam Long subject, @RequestParam Long section,
                                         @RequestParam MultipartFile file, Model model) {
        return answer(() -> {
            if (file.isEmpty() || file.getSize() > MAX_UPLOAD) {
                throw new IllegalArgumentException("Choose an Excel file under 2 MB.");
            }
            MarksData.Sheet sheet = marks.sheet(scope(model, exam, grade, medium), subject, section, false);
            if ("SUBMITTED".equals(sheet.status())) {
                throw new IllegalArgumentException("These marks are submitted and locked.");
            }
            try {
                return MarkWorkbook.read(file.getBytes(), sheet);
            } catch (IOException e) {
                throw new IllegalArgumentException("The file could not be read.");
            }
        });
    }

    private static boolean admin(Authentication login) {
        return login.getAuthorities().stream().anyMatch(a -> a.getAuthority().equals("ROLE_ADMIN")
                || a.getAuthority().equals("ROLE_SUPERADMIN"));
    }

    private ExamMarkService.Scope scope(Model model, Long exam, Long grade, Long medium) {
        School school = (School) model.getAttribute("school");
        AcademicYear year = (AcademicYear) model.getAttribute("academicYear");
        if (school == null || year == null) {
            throw new IllegalArgumentException("Your login is not linked to a branch and session.");
        }
        return new ExamMarkService.Scope(school, year, lookup.exam(exam, school.getId(), year.getId()), grade, medium);
    }

    private static ResponseEntity<Object> answer(Supplier<Object> action) {
        try {
            return ResponseEntity.ok(action.get());
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
        } catch (DataIntegrityViolationException | OptimisticLockingFailureException e) {
            log.warn("Marks data conflict", e);
            return ResponseEntity.badRequest().body(Map.of("error",
                    "Someone else changed these marks. Reload the sheet and try again."));
        } catch (Exception e) {
            log.error("Marks entry action failed", e);
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                    .body(Map.of("error", "Something went wrong. Please try again."));
        }
    }
}
