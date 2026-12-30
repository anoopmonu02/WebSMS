package com.smsweb.sms.controllers.exam;

import com.smsweb.sms.models.exam.ExamType;
import com.smsweb.sms.config.permission.CheckAccess;
import com.smsweb.sms.controllers.BaseController;
import com.smsweb.sms.models.admin.AcademicYear;
import com.smsweb.sms.models.admin.ExamDetails;
import com.smsweb.sms.models.admin.School;
import com.smsweb.sms.models.permission.AccessType;
import com.smsweb.sms.services.exam.*;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.ModelAndView;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.util.Locale;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/** Reports > Examination Reports: a selector page for each print, and the printable page itself. */
@Controller
@RequestMapping("/exam/reports")
@PreAuthorize("hasAnyRole('ROLE_ADMIN','ROLE_SUPERADMIN','ROLE_STAFF')")
public class ExamPrintController extends BaseController {
    private static final String NO_BRANCH = "Your login is not linked to a branch and session.";

    private final ExamLookup lookup;
    private final ExamPrintService prints;
    private final PrintHeaderService printHeaders;
    private final ExamSettingsService settings;
    private final ReportCardService reportCards;
    private final ExamRegisterService registers;

    public ExamPrintController(ExamLookup lookup, ExamPrintService prints, PrintHeaderService printHeaders,
                               ExamSettingsService settings, ReportCardService reportCards,
                               ExamRegisterService registers) {
        this.reportCards = reportCards;
        this.registers = registers;
        this.lookup = lookup;
        this.prints = prints;
        this.printHeaders = printHeaders;
        this.settings = settings;
    }

    /** One selector page: what it is called, and which extra choices it needs. */
    public record Report(String path, String title, String subtitle, boolean byGrade, boolean bySection,
                         boolean bySubject) {
    }

    private static final Report TIMETABLE = new Report("timetable", "Exam Timetable",
            "The timetable of all wings, in Hindi.", false, false, false);
    private static final Report ROLL_LIST = new Report("roll-list", "Roll List",
            "Roll numbers of one grade.", true, true, false);
    private static final Report ADMIT = new Report("admit-cards", "Admit Cards",
            "Cards for eligible students of one grade.", true, true, false);
    private static final Report DESK = new Report("desk-slips", "Desk Slips",
            "Slips to put on the exam desks.", true, true, false);
    private static final Report ATTENDANCE = new Report("attendance", "Attendance Sheets",
            "One sheet per section, with a column for each paper date.", true, true, false);
    private static final Report AWARD = new Report("award-blank", "Award Blanks",
            "Blank marks sheets for each subject.", true, false, true);

    private static final Report CARDS = new Report("report-cards", "Report Cards",
            "One page per student, from the processed results.", true, true, false);

    private static final Report MARK_SHEET = new Report("mark-sheet", "Blank Mark Sheets",
            "Sheets to fill by hand, with question boxes and a total.", true, true, true);
    private static final Report MARKS_LIST = new Report("marks-list", "Marks Check List",
            "Entered marks of every student on one sheet, to check against the answer books.", true, true, true);
    private static final Report TABULATION = new Report("tabulation", "Tabulation Register",
            "Every student's marks and result on one register, from the processed results.", true, true, false);
    private static final Report ANALYSIS = new Report("analysis", "Result Analysis",
            "Pass percentage, subject-wise figures and toppers of one grade.", true, false, false);

    /** A wrong or unfinished choice is explained on a plain page instead of the general error page. */
    @ExceptionHandler(IllegalArgumentException.class)
    public ModelAndView explain(IllegalArgumentException e) {
        return new ModelAndView("exam/print/message", "message", e.getMessage());
    }

    /* ── Selector pages ──────────────────────────────────────────────────── */

    @CheckAccess(screen = "EXAM_REPORT_TIMETABLE", type = AccessType.VIEW)
    @GetMapping("/timetable")
    public String timetablePage(@RequestParam(required = false) Long exam, @RequestParam(required = false) Long medium,
                                Model model) {
        String view = page(TIMETABLE, exam, null, medium, model);
        if (exam != null && medium != null && ready(model)) {
            model.addAttribute("note", prints.note(school(model).getId(), exam(model, exam).getId()));
        }
        return view;
    }

    @CheckAccess(screen = "EXAM_REPORT_TIMETABLE", type = AccessType.EDIT)
    @PostMapping("/timetable/note")
    public String saveNote(@RequestParam Long exam, @RequestParam Long medium, @RequestParam String note,
                           Model model, RedirectAttributes redirect) {
        try {
            prints.saveNote(school(model).getId(), exam(model, exam), note);
            redirect.addFlashAttribute("saved", "Notes saved.");
        } catch (IllegalArgumentException e) {
            redirect.addFlashAttribute("failed", e.getMessage());
        }
        redirect.addAttribute("exam", exam);
        redirect.addAttribute("medium", medium);
        return "redirect:/exam/reports/timetable";
    }

    @CheckAccess(screen = "EXAM_REPORT_ROLL_LIST", type = AccessType.VIEW)
    @GetMapping("/roll-list")
    public String rollListPage(@RequestParam(required = false) Long exam, @RequestParam(required = false) Long grade,
                               @RequestParam(required = false) Long medium, Model model) {
        return page(ROLL_LIST, exam, grade, medium, model);
    }

    @CheckAccess(screen = "EXAM_REPORT_ADMIT_CARD", type = AccessType.VIEW)
    @GetMapping("/admit-cards")
    public String admitPage(@RequestParam(required = false) Long exam, @RequestParam(required = false) Long grade,
                            @RequestParam(required = false) Long medium, Model model) {
        return page(ADMIT, exam, grade, medium, model);
    }

    @CheckAccess(screen = "EXAM_REPORT_DESK_SLIP", type = AccessType.VIEW)
    @GetMapping("/desk-slips")
    public String deskPage(@RequestParam(required = false) Long exam, @RequestParam(required = false) Long grade,
                           @RequestParam(required = false) Long medium, Model model) {
        return page(DESK, exam, grade, medium, model);
    }

    @CheckAccess(screen = "EXAM_REPORT_ATTENDANCE_SHEET", type = AccessType.VIEW)
    @GetMapping("/attendance")
    public String attendancePage(@RequestParam(required = false) Long exam, @RequestParam(required = false) Long grade,
                                 @RequestParam(required = false) Long medium, Model model) {
        return page(ATTENDANCE, exam, grade, medium, model);
    }

    @CheckAccess(screen = "EXAM_REPORT_AWARD_BLANK", type = AccessType.VIEW)
    @GetMapping("/award-blank")
    public String awardPage(@RequestParam(required = false) Long exam, @RequestParam(required = false) Long grade,
                            @RequestParam(required = false) Long medium, Model model) {
        return page(AWARD, exam, grade, medium, model);
    }

    @CheckAccess(screen = "EXAM_REPORT_CARD", type = AccessType.VIEW)
    @GetMapping("/report-cards")
    public String reportCardPage(@RequestParam(required = false) Long exam, @RequestParam(required = false) Long grade,
                                 @RequestParam(required = false) Long medium, Model model) {
        return page(CARDS, exam, grade, medium, model);
    }

    @CheckAccess(screen = "EXAM_REPORT_MARK_SHEET", type = AccessType.VIEW)
    @GetMapping("/mark-sheet")
    public String markSheetPage(@RequestParam(required = false) Long exam, @RequestParam(required = false) Long grade,
                                @RequestParam(required = false) Long medium, Model model) {
        return page(MARK_SHEET, exam, grade, medium, model);
    }

    @CheckAccess(screen = "EXAM_MARKS", type = AccessType.VIEW)
    @GetMapping("/marks-list")
    public String marksListPage(@RequestParam(required = false) Long exam, @RequestParam(required = false) Long grade,
                                @RequestParam(required = false) Long medium, Model model) {
        return page(MARKS_LIST, exam, grade, medium, model);
    }

    @CheckAccess(screen = "EXAM_REPORT_TABULATION", type = AccessType.VIEW)
    @GetMapping("/tabulation")
    public String tabulationPage(@RequestParam(required = false) Long exam, @RequestParam(required = false) Long grade,
                                 @RequestParam(required = false) Long medium, Model model) {
        return page(TABULATION, exam, grade, medium, model);
    }

    @CheckAccess(screen = "EXAM_REPORT_ANALYSIS", type = AccessType.VIEW)
    @GetMapping("/analysis")
    public String analysisPage(@RequestParam(required = false) Long exam, @RequestParam(required = false) Long grade,
                               @RequestParam(required = false) Long medium, Model model) {
        return page(ANALYSIS, exam, grade, medium, model);
    }

    /* ── Printable pages ─────────────────────────────────────────────────── */

    @CheckAccess(screen = "EXAM_REPORT_TIMETABLE", type = AccessType.VIEW)
    @GetMapping("/timetable/print")
    public String timetablePrint(@RequestParam Long exam, @RequestParam Long medium, Model model) {
        School school = school(model);
        ExamDetails details = exam(model, exam);
        model.addAttribute("headerView", printHeaders.view(school.getId(), true));
        model.addAttribute("table", prints.timetable(school, details, lookup.medium(medium).getId()));
        return "exam/print/timetable";
    }

    @CheckAccess(screen = "EXAM_REPORT_ROLL_LIST", type = AccessType.VIEW)
    @GetMapping("/roll-list/print")
    public String rollListPrint(@RequestParam Long exam, @RequestParam Long grade, @RequestParam Long medium,
                                @RequestParam(required = false) String section, Model model) {
        ExamDetails details = common(exam, grade, medium, model);
        model.addAttribute("section", section);
        model.addAttribute("rows", prints.students(school(model), year(model), details, grade, medium, section));
        return "exam/roll-list-print";
    }

    @CheckAccess(screen = "EXAM_REPORT_ADMIT_CARD", type = AccessType.VIEW)
    @GetMapping("/admit-cards/print")
    public String admitPrint(@RequestParam Long exam, @RequestParam Long grade, @RequestParam Long medium,
                             @RequestParam(required = false) String section, Model model) {
        ExamDetails details = common(exam, grade, medium, model);
        ExamSettings s = settings.load(school(model).getId());
        ExamPrintService.AdmitCards admit = prints.admitCards(school(model), year(model), details, grade, medium,
                section, s.isAdmitShowDates());
        int perPage = "2".equals(s.getAdmitPerPage()) ? 2 : 4;
        model.addAttribute("admit", admit);
        model.addAttribute("perPage", perPage);
        model.addAttribute("pages", chunks(admit.cards(), perPage));
        model.addAttribute("admitNote", s.getAdmitCardNote());
        return "exam/print/admit-cards";
    }

    /** A desk slip with the roll number already in words. */
    public record Slip(RollNumberService.Row student, String words) {
    }

    @CheckAccess(screen = "EXAM_REPORT_DESK_SLIP", type = AccessType.VIEW)
    @GetMapping("/desk-slips/print")
    public String deskPrint(@RequestParam Long exam, @RequestParam Long grade, @RequestParam Long medium,
                            @RequestParam(required = false) String section, Model model) {
        ExamDetails details = common(exam, grade, medium, model);
        ExamSettings s = settings.load(school(model).getId());
        boolean hindi = !"EN".equals(s.getRollWordsLang());
        List<Slip> slips = prints.students(school(model), year(model), details, grade, medium, section).stream()
                .map(r -> new Slip(r, RollWords.of(r.rollNo(), hindi))).toList();
        int perPage = Integer.parseInt(s.getDeskSlipsPerPage());
        model.addAttribute("hindi", hindi);
        model.addAttribute("perPage", perPage);
        model.addAttribute("pages", chunks(slips, perPage));
        return "exam/print/desk-slips";
    }

    @CheckAccess(screen = "EXAM_REPORT_ATTENDANCE_SHEET", type = AccessType.VIEW)
    @GetMapping("/attendance/print")
    public String attendancePrint(@RequestParam Long exam, @RequestParam Long grade, @RequestParam Long medium,
                                  @RequestParam(required = false) String section, Model model) {
        ExamDetails details = common(exam, grade, medium, model);
        model.addAttribute("attendance",
                prints.attendance(school(model), year(model), details, grade, medium, section));
        return "exam/print/attendance";
    }

    @CheckAccess(screen = "EXAM_REPORT_AWARD_BLANK", type = AccessType.VIEW)
    @GetMapping("/award-blank/print")
    public String awardPrint(@RequestParam Long exam, @RequestParam Long grade, @RequestParam Long medium,
                             @RequestParam(required = false) Long subject, Model model) {
        ExamDetails details = common(exam, grade, medium, model);
        model.addAttribute("award", prints.award(school(model), year(model), details, grade, medium, subject));
        return "exam/print/award-blank";
    }

    @CheckAccess(screen = "EXAM_REPORT_CARD", type = AccessType.VIEW)
    @GetMapping("/report-cards/print")
    public String reportCardPrint(@RequestParam Long exam, @RequestParam Long grade, @RequestParam Long medium,
                                  @RequestParam(required = false) String section, Model model) {
        ExamDetails details = common(exam, grade, medium, model);
        ExamSettings s = settings.load(school(model).getId());
        ExamMarkService.Scope scope = new ExamMarkService.Scope(school(model), year(model), details, grade, medium);
        model.addAttribute("report", reportCards.cards(scope, section, s));
        model.addAttribute("signLabels", cardSignLabels(s.getSignLabels()));
        model.addAttribute("guardianAt", guardianBox(s.getSignLabels()));
        model.addAttribute("note", s.getMarksheetNote());
        model.addAttribute("stampAt", printHeaders.stamp(school(model).getId()).isPresent()
                ? principalBox(s.getSignLabels()) : -1);
        model.addAttribute("resultDate", details.getResultDate());
        model.addAttribute("showRank", details.getExamination().getExamType() == ExamType.ANNUAL);
        model.addAttribute("cardSession", String.valueOf(details.getAcademicYear().getSessionFormat())
                .replaceAll("\\s*-\\s*", " - "));
        return "exam/print/report-cards";
    }

    @CheckAccess(screen = "EXAM_REPORT_MARK_SHEET", type = AccessType.VIEW)
    @GetMapping("/mark-sheet/print")
    public String markSheetPrint(@RequestParam Long exam, @RequestParam Long grade, @RequestParam Long medium,
                                 @RequestParam(required = false) String section,
                                 @RequestParam(required = false) Long subject, Model model) {
        ExamDetails details = common(exam, grade, medium, model);
        model.addAttribute("report", registers.markSheets(scope(model, details, grade, medium), subject, section));
        return "exam/print/mark-sheet";
    }

    @CheckAccess(screen = "EXAM_MARKS", type = AccessType.VIEW)
    @GetMapping("/marks-list/print")
    public String marksListPrint(@RequestParam Long exam, @RequestParam Long grade, @RequestParam Long medium,
                                 @RequestParam(required = false) String section,
                                 @RequestParam(required = false) Long subject, Model model) {
        ExamDetails details = common(exam, grade, medium, model);
        model.addAttribute("report", registers.checkList(scope(model, details, grade, medium), subject, section));
        return "exam/print/marks-list";
    }

    @CheckAccess(screen = "EXAM_REPORT_TABULATION", type = AccessType.VIEW)
    @GetMapping("/tabulation/print")
    public String tabulationPrint(@RequestParam Long exam, @RequestParam Long grade, @RequestParam Long medium,
                                  @RequestParam(required = false) String section, Model model) {
        ExamDetails details = common(exam, grade, medium, model);
        model.addAttribute("report", registers.tabulation(scope(model, details, grade, medium), section));
        model.addAttribute("signLabels", settings.load(school(model).getId()).getSignLabels());
        return "exam/print/tabulation";
    }

    @CheckAccess(screen = "EXAM_REPORT_ANALYSIS", type = AccessType.VIEW)
    @GetMapping("/analysis/print")
    public String analysisPrint(@RequestParam Long exam, @RequestParam Long grade, @RequestParam Long medium,
                                Model model) {
        ExamDetails details = common(exam, grade, medium, model);
        model.addAttribute("report", registers.analysis(scope(model, details, grade, medium)));
        model.addAttribute("signLabels", settings.load(school(model).getId()).getSignLabels());
        return "exam/print/analysis";
    }

    /* ── Helpers ─────────────────────────────────────────────────────────── */

    private String page(Report report, Long exam, Long grade, Long medium, Model model) {
        boolean ready = ready(model);
        model.addAttribute("report", report);
        model.addAttribute("hasBranch", ready);
        /* Loads the table scripts, for the toppers table of the result analysis. */
        model.addAttribute("page", "datatable");
        model.addAttribute("exams", ready ? lookup.exams(school(model).getId(), year(model).getId()) : List.of());
        model.addAttribute("grades", lookup.grades());
        model.addAttribute("mediums", lookup.mediums());
        model.addAttribute("examId", exam);
        model.addAttribute("gradeId", grade);
        model.addAttribute("mediumId", medium);
        boolean chosen = ready && exam != null && medium != null && (grade != null || !report.byGrade());
        model.addAttribute("chosen", chosen);
        if (chosen && report.bySection()) {
            model.addAttribute("sections",
                    prints.sections(school(model), year(model), exam(model, exam), grade, medium));
        }
        if (chosen && report.bySubject()) {
            model.addAttribute("subjects", prints.subjects(exam(model, exam), grade, medium));
        }
        return "exam/report-select";
    }

    /** Header and titles shared by the English prints. */
    private ExamDetails common(Long examId, Long grade, Long medium, Model model) {
        ExamDetails details = exam(model, examId);
        model.addAttribute("headerView", printHeaders.view(school(model).getId(), false));
        model.addAttribute("examName", details.getExamination().getExaminationName());
        model.addAttribute("sessionName", details.getAcademicYear().getSessionFormat());
        model.addAttribute("grade", lookup.grade(grade).getGradeName());
        model.addAttribute("gradeName", ExamLookup.gradeLabel(lookup.grade(grade)));
        model.addAttribute("mediumName", lookup.medium(medium).getMediumName());
        return details;
    }

    /** The signature box the stamp goes over: the one labelled for the principal, else the last one. */
    /** The report card prints "Guardian's Sign" and so on; a label the school worded itself is kept as typed. */
    private static List<String> cardSignLabels(List<String> labels) {
        return labels.stream()
                .map(label -> Set.of("Guardian", "Class Teacher", "Principal").contains(label) ? label + "'s Sign" : label)
                .toList();
    }

    /** The box that also asks for the mobile number: the guardian's, else the first. */
    private static int guardianBox(List<String> labels) {
        for (int i = 0; i < labels.size(); i++) {
            String label = labels.get(i).toLowerCase(Locale.ROOT);
            if (label.contains("guardian") || label.contains("अभिभावक")) {
                return i;
            }
        }
        return 0;
    }

    private static int principalBox(List<String> labels) {
        for (int i = 0; i < labels.size(); i++) {
            String label = labels.get(i).toLowerCase(Locale.ROOT);
            if (label.contains("principal") || label.contains("प्रधान") || label.contains("प्राचार्य")) {
                return i;
            }
        }
        return labels.size() - 1;
    }

    private ExamMarkService.Scope scope(Model model, ExamDetails details, Long grade, Long medium) {
        return new ExamMarkService.Scope(school(model), year(model), details, grade, medium);
    }

    private static <T> List<List<T>> chunks(List<T> items, int size) {
        List<List<T>> pages = new ArrayList<>();
        for (int i = 0; i < items.size(); i += size) {
            pages.add(items.subList(i, Math.min(i + size, items.size())));
        }
        return pages;
    }

    private static boolean ready(Model model) {
        return model.getAttribute("school") != null && model.getAttribute("academicYear") != null;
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
}
