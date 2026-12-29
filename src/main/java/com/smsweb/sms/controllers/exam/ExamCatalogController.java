package com.smsweb.sms.controllers.exam;

import com.smsweb.sms.config.permission.CheckAccess;
import com.smsweb.sms.controllers.BaseController;
import com.smsweb.sms.models.exam.ResultType;
import com.smsweb.sms.models.permission.AccessType;
import com.smsweb.sms.services.exam.ExamPartService;
import com.smsweb.sms.services.exam.SubjectService;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

/** Global Settings: Subjects and Paper Types (shared by all branches). */
@Controller
@RequestMapping("/universal")
@PreAuthorize("hasAnyRole('ROLE_ADMIN','ROLE_SUPERADMIN','ROLE_STAFF')")
public class ExamCatalogController extends BaseController {
    private final SubjectService subjectService;
    private final ExamPartService examPartService;

    public ExamCatalogController(SubjectService subjectService, ExamPartService examPartService) {
        this.subjectService = subjectService;
        this.examPartService = examPartService;
    }

    @CheckAccess(screen = "GLOBAL_SUBJECT", type = AccessType.VIEW)
    @GetMapping("/subject")
    public String subjects(Model model) {
        model.addAttribute("subjects", subjectService.getAll());
        return "universal/subject";
    }

    @CheckAccess(screen = "GLOBAL_SUBJECT", type = AccessType.CREATE)
    @PostMapping("/subject")
    public String createSubject(@RequestParam String subjectName, @RequestParam(required = false) String shortName,
                                @RequestParam(required = false) String localName,
                                @RequestParam ResultType resultType,
                                @RequestParam(defaultValue = "0") int sortOrder, RedirectAttributes ra) {
        ExamActions.run(ra, "Subject saved.", "A subject with this name already exists.",
                () -> subjectService.save(null, subjectName, shortName, localName, resultType, sortOrder, true));
        return "redirect:/universal/subject";
    }

    @CheckAccess(screen = "GLOBAL_SUBJECT", type = AccessType.EDIT)
    @PostMapping("/subject/{id}")
    public String updateSubject(@PathVariable Long id, @RequestParam String subjectName,
                                @RequestParam(required = false) String shortName,
                                @RequestParam(required = false) String localName,
                                @RequestParam ResultType resultType,
                                @RequestParam(defaultValue = "0") int sortOrder,
                                @RequestParam(defaultValue = "false") boolean active, RedirectAttributes ra) {
        ExamActions.run(ra, "Subject updated.", "A subject with this name already exists.",
                () -> subjectService.save(id, subjectName, shortName, localName, resultType, sortOrder, active));
        return "redirect:/universal/subject";
    }

    @CheckAccess(screen = "GLOBAL_SUBJECT", type = AccessType.DELETE)
    @PostMapping("/subject/delete/{id}")
    public String deleteSubject(@PathVariable Long id, RedirectAttributes ra) {
        ExamActions.run(ra, "Subject deleted.", "This subject is in use. Set it Inactive instead.",
                () -> subjectService.delete(id));
        return "redirect:/universal/subject";
    }

    @CheckAccess(screen = "GLOBAL_EXAM_PART", type = AccessType.VIEW)
    @GetMapping("/exam-part")
    public String examParts(Model model) {
        model.addAttribute("parts", examPartService.getAll());
        return "universal/exam-part";
    }

    @CheckAccess(screen = "GLOBAL_EXAM_PART", type = AccessType.CREATE)
    @PostMapping("/exam-part")
    public String createExamPart(@RequestParam String partName, @RequestParam(required = false) String shortLabel,
                                 @RequestParam(required = false) String localName,
                                 @RequestParam(defaultValue = "0") int sortOrder, RedirectAttributes ra) {
        ExamActions.run(ra, "Paper type saved.", "A paper type with this name already exists.",
                () -> examPartService.save(null, partName, shortLabel, localName, sortOrder, true));
        return "redirect:/universal/exam-part";
    }

    @CheckAccess(screen = "GLOBAL_EXAM_PART", type = AccessType.EDIT)
    @PostMapping("/exam-part/{id}")
    public String updateExamPart(@PathVariable Long id, @RequestParam String partName,
                                 @RequestParam(required = false) String shortLabel,
                                 @RequestParam(required = false) String localName,
                                 @RequestParam(defaultValue = "0") int sortOrder,
                                 @RequestParam(defaultValue = "false") boolean active, RedirectAttributes ra) {
        ExamActions.run(ra, "Paper type updated.", "A paper type with this name already exists.",
                () -> examPartService.save(id, partName, shortLabel, localName, sortOrder, active));
        return "redirect:/universal/exam-part";
    }

    @CheckAccess(screen = "GLOBAL_EXAM_PART", type = AccessType.DELETE)
    @PostMapping("/exam-part/delete/{id}")
    public String deleteExamPart(@PathVariable Long id, RedirectAttributes ra) {
        ExamActions.run(ra, "Paper type deleted.", "This paper type is in use. Set it Inactive instead.",
                () -> examPartService.delete(id));
        return "redirect:/universal/exam-part";
    }
}
