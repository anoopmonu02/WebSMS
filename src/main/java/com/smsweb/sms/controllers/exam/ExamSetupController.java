package com.smsweb.sms.controllers.exam;

import com.smsweb.sms.config.permission.CheckAccess;
import com.smsweb.sms.controllers.BaseController;
import com.smsweb.sms.models.admin.School;
import com.smsweb.sms.models.exam.GradeScale;
import com.smsweb.sms.models.exam.RollNoOrder;
import com.smsweb.sms.models.permission.AccessType;
import com.smsweb.sms.services.exam.BandInput;
import com.smsweb.sms.services.exam.ExamWingService;
import com.smsweb.sms.services.exam.GradeScaleForm;
import com.smsweb.sms.services.exam.GradeScaleService;
import com.smsweb.sms.services.universal.GradeService;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.util.*;

/** Examination menu: branch-wise masters. */
@Controller
@RequestMapping("/exam")
@PreAuthorize("hasAnyRole('ROLE_ADMIN','ROLE_SUPERADMIN','ROLE_STAFF')")
public class ExamSetupController extends BaseController {
    private static final String NO_BRANCH = "Your login is not linked to a branch, so there is nothing to show here.";

    private final GradeScaleService gradeScaleService;
    private final ExamWingService examWingService;
    private final GradeService gradeService;

    public ExamSetupController(GradeScaleService gradeScaleService, ExamWingService examWingService,
                               GradeService gradeService) {
        this.gradeScaleService = gradeScaleService;
        this.examWingService = examWingService;
        this.gradeService = gradeService;
    }

    /* ── Grade & Division Scales ─────────────────────────────────────────── */

    @CheckAccess(screen = "EXAM_SCALE", type = AccessType.VIEW)
    @GetMapping("/scale")
    public String scales(Model model) {
        School school = (School) model.getAttribute("school");
        model.addAttribute("hasBranch", school != null);
        model.addAttribute("scales", school == null ? List.of() : gradeScaleService.getAll(school));
        return "exam/grade-scale";
    }

    @CheckAccess(screen = "EXAM_SCALE", type = AccessType.CREATE)
    @GetMapping("/scale/add")
    public String addScale(Model model) {
        if (!model.containsAttribute("form")) {
            GradeScaleForm form = new GradeScaleForm();
            form.getBands().add(new BandInput());
            model.addAttribute("form", form);
        }
        model.addAttribute("scaleId", null);
        return "exam/grade-scale-form";
    }

    @CheckAccess(screen = "EXAM_SCALE", type = AccessType.EDIT)
    @GetMapping("/scale/edit/{id}")
    public String editScale(@PathVariable Long id, Model model, RedirectAttributes ra) {
        School school = (School) model.getAttribute("school");
        if (!model.containsAttribute("form")) {
            GradeScale scale;
            try {
                scale = gradeScaleService.get(id, requireBranch(school));
            } catch (IllegalArgumentException e) {
                ra.addFlashAttribute("error", e.getMessage());
                return "redirect:/exam/scale";
            }
            GradeScaleForm form = new GradeScaleForm();
            form.setScaleName(scale.getScaleName());
            form.setScaleType(scale.getScaleType());
            form.setActive(scale.isActive());
            scale.getBands().forEach(b -> {
                BandInput input = new BandInput();
                input.setGradeLabel(b.getGradeLabel());
                input.setLocalLabel(b.getLocalLabel());
                input.setMinPercent(b.getMinPercent());
                input.setMaxPercent(b.getMaxPercent());
                input.setRemark(b.getRemark());
                form.getBands().add(input);
            });
            model.addAttribute("form", form);
        }
        model.addAttribute("scaleId", id);
        return "exam/grade-scale-form";
    }

    @CheckAccess(screen = "EXAM_SCALE", type = AccessType.CREATE)
    @PostMapping("/scale")
    public String createScale(@ModelAttribute("form") GradeScaleForm form, BindingResult result,
                              Model model, RedirectAttributes ra) {
        School school = (School) model.getAttribute("school");
        form.getBands().removeIf(Objects::isNull);
        if (ExamActions.run(ra, "Scale saved.", "A scale with this name already exists.", () -> {
            requireReadable(result);
            gradeScaleService.save(null, form, requireBranch(school));
        })) {
            return "redirect:/exam/scale";
        }
        // Give the typed values back so nothing has to be entered again.
        ra.addFlashAttribute("form", form);
        return "redirect:/exam/scale/add";
    }

    @CheckAccess(screen = "EXAM_SCALE", type = AccessType.EDIT)
    @PostMapping("/scale/{id}")
    public String updateScale(@PathVariable Long id, @ModelAttribute("form") GradeScaleForm form,
                              BindingResult result, Model model, RedirectAttributes ra) {
        School school = (School) model.getAttribute("school");
        form.getBands().removeIf(Objects::isNull);
        if (ExamActions.run(ra, "Scale updated.", "A scale with this name already exists.", () -> {
            requireReadable(result);
            gradeScaleService.save(id, form, requireBranch(school));
        })) {
            return "redirect:/exam/scale";
        }
        ra.addFlashAttribute("form", form);
        return "redirect:/exam/scale/edit/" + id;
    }

    @CheckAccess(screen = "EXAM_SCALE", type = AccessType.DELETE)
    @PostMapping("/scale/delete/{id}")
    public String deleteScale(@PathVariable Long id, Model model, RedirectAttributes ra) {
        School school = (School) model.getAttribute("school");
        ExamActions.run(ra, "Scale deleted.", "This scale is in use. Set it Inactive instead.",
                () -> gradeScaleService.delete(id, requireBranch(school)));
        return "redirect:/exam/scale";
    }

    /* ── Wings ───────────────────────────────────────────────────────────── */

    @CheckAccess(screen = "EXAM_WING", type = AccessType.VIEW)
    @GetMapping("/wing")
    public String wings(Model model) {
        School school = (School) model.getAttribute("school");
        var wings = school == null ? List.<com.smsweb.sms.models.exam.ExamWing>of() : examWingService.getAll(school);
        Map<Long, String> takenBy = new HashMap<>();
        Map<Long, Set<Long>> selected = new HashMap<>();
        wings.forEach(w -> {
            Set<Long> ids = new HashSet<>();
            w.getClasses().forEach(c -> {
                ids.add(c.getGrade().getId());
                takenBy.put(c.getGrade().getId(), w.getWingName());
            });
            selected.put(w.getId(), ids);
        });
        model.addAttribute("hasBranch", school != null);
        model.addAttribute("wings", wings);
        model.addAttribute("grades", gradeService.getAllGrades().stream()
                .sorted(Comparator.comparing(g -> g.getId())).toList());
        model.addAttribute("takenBy", takenBy);
        model.addAttribute("selected", selected);
        return "exam/wing";
    }

    @CheckAccess(screen = "EXAM_WING", type = AccessType.CREATE)
    @PostMapping("/wing")
    public String createWing(@RequestParam String wingName, @RequestParam(required = false) String localName,
                             @RequestParam(defaultValue = "0") int sortOrder,
                             @RequestParam RollNoOrder rollNoOrder,
                             @RequestParam(required = false) List<Long> gradeIds,
                             Model model, RedirectAttributes ra) {
        School school = (School) model.getAttribute("school");
        ExamActions.run(ra, "Wing saved.", "A wing with this name already exists.",
                () -> examWingService.save(null, wingName, localName, sortOrder, rollNoOrder, true,
                        gradeIds, requireBranch(school)));
        return "redirect:/exam/wing";
    }

    @CheckAccess(screen = "EXAM_WING", type = AccessType.EDIT)
    @PostMapping("/wing/{id}")
    public String updateWing(@PathVariable Long id, @RequestParam String wingName,
                             @RequestParam(required = false) String localName,
                             @RequestParam(defaultValue = "0") int sortOrder,
                             @RequestParam RollNoOrder rollNoOrder,
                             @RequestParam(defaultValue = "false") boolean active,
                             @RequestParam(required = false) List<Long> gradeIds,
                             Model model, RedirectAttributes ra) {
        School school = (School) model.getAttribute("school");
        ExamActions.run(ra, "Wing updated.", "A wing with this name already exists.",
                () -> examWingService.save(id, wingName, localName, sortOrder, rollNoOrder, active,
                        gradeIds, requireBranch(school)));
        return "redirect:/exam/wing";
    }

    @CheckAccess(screen = "EXAM_WING", type = AccessType.DELETE)
    @PostMapping("/wing/delete/{id}")
    public String deleteWing(@PathVariable Long id, Model model, RedirectAttributes ra) {
        School school = (School) model.getAttribute("school");
        ExamActions.run(ra, "Wing deleted.", "This wing is in use. Set it Inactive instead.",
                () -> examWingService.delete(id, requireBranch(school)));
        return "redirect:/exam/wing";
    }

    private static void requireReadable(BindingResult result) {
        if (result.hasErrors()) {
            throw new IllegalArgumentException("Check the percentages: some values are not numbers.");
        }
    }

    private static School requireBranch(School school) {
        if (school == null) {
            throw new IllegalArgumentException(NO_BRANCH);
        }
        return school;
    }
}
