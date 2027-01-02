package com.smsweb.sms.services.automation;

import com.smsweb.sms.models.Users.UserEntity;
import com.smsweb.sms.models.admin.AcademicYear;
import com.smsweb.sms.models.admin.Holiday;
import com.smsweb.sms.models.admin.School;
import com.smsweb.sms.models.fees.FeeSubmission;
import com.smsweb.sms.models.fees.FeeSubmissionPaymentBreakup;
import com.smsweb.sms.models.student.AcademicStudent;
import com.smsweb.sms.repositories.admin.AcademicyearRepository;
import com.smsweb.sms.repositories.admin.HolidayRepository;
import com.smsweb.sms.repositories.admin.SchoolRepository;
import com.smsweb.sms.repositories.fees.FeeSubmissionRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.util.HtmlUtils;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Date;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

/**
 * Daily fee report email: the receipts collected and cancelled on one day, with totals by payment mode.
 * Data is read and rendered inside a short read-only transaction; the email is sent after it has closed.
 */
@Service
public class DailyFeeReportService {

    private static final DateTimeFormatter LONG_DAY = DateTimeFormatter.ofPattern("EEEE, dd MMMM yyyy", Locale.ENGLISH);
    private static final DateTimeFormatter SHORT_DAY = DateTimeFormatter.ofPattern("dd MMM yyyy", Locale.ENGLISH);
    /** Keeps the email under the size at which mail apps cut it off. Totals always include every receipt. */
    private static final int MAX_ROWS = 200;

    private static final String CELL = "padding:8px 6px;border-bottom:1px solid #eef2f7;font-size:13px;text-align:left";
    private static final String HEAD = "padding:8px 6px;border-bottom:1px solid #e2e8f0;font-size:12px;color:#475569;background:#f1f5f9;text-align:left";

    private final FeeSubmissionRepository feeRepository;
    private final SchoolRepository schoolRepository;
    private final AcademicyearRepository academicyearRepository;
    private final HolidayRepository holidayRepository;
    private final AutomationMailService mailService;
    private final AutomationSettingsService settingsService;
    private final TransactionTemplate readOnlyTx;

    public DailyFeeReportService(FeeSubmissionRepository feeRepository,
                                 SchoolRepository schoolRepository,
                                 AcademicyearRepository academicyearRepository,
                                 HolidayRepository holidayRepository,
                                 AutomationMailService mailService,
                                 AutomationSettingsService settingsService,
                                 PlatformTransactionManager transactionManager) {
        this.feeRepository = feeRepository;
        this.schoolRepository = schoolRepository;
        this.academicyearRepository = academicyearRepository;
        this.holidayRepository = holidayRepository;
        this.mailService = mailService;
        this.settingsService = settingsService;
        this.readOnlyTx = new TransactionTemplate(transactionManager);
        this.readOnlyTx.setReadOnly(true);
    }

    /**
     * The scheduled run.
     *
     * @return true when the job is finished for today (sent, or skipped for a Sunday or holiday);
     *         an exception means "try again shortly"
     */
    public boolean sendScheduled(AutomationSettings settings, LocalDate today) throws Exception {
        if (today.getDayOfWeek() == DayOfWeek.SUNDAY || isHoliday(settings.getSchoolId(), today)) {
            return true;
        }
        send(settings, today);
        return true;
    }

    /** Builds and sends the report of the given day to the saved receivers. */
    public void send(AutomationSettings settings, LocalDate day) throws Exception {
        Report report = readOnlyTx.execute(status -> build(settings.getSchoolId(), day));
        mailService.send(settings, settings.getFeeReportRecipients(), report.subject, report.html, true);
        settingsService.markSent(AutomationSettingsService.JOB_FEE_REPORT, settings.getSchoolId());
    }

    private record Report(String subject, String html) {
    }

    private Report build(Long schoolId, LocalDate day) {
        Date from = startOf(day);
        Date to = startOf(day.plusDays(1));
        List<FeeSubmission> collected = feeRepository.findCollectedForDailyReport(schoolId, from, to);
        List<FeeSubmission> cancelled = feeRepository.findCancelledForDailyReport(schoolId, from, to);
        String schoolName = schoolRepository.findById(schoolId).map(School::getSchoolName).orElse("School " + schoolId);

        BigDecimal collectedTotal = total(collected);
        BigDecimal cancelledTotal = total(cancelled);
        String subject = "Daily fee report, " + day.format(SHORT_DAY) + ": " + money(collectedTotal) + " collected, "
                + cancelled.size() + " cancelled - " + schoolName;

        StringBuilder h = new StringBuilder();
        h.append("<div style=\"background:#e9eef5;padding:16px 8px;font-family:Arial,sans-serif;color:#0f172a\">")
         .append("<div style=\"max-width:640px;margin:0 auto;background:#ffffff;border-radius:12px;overflow:hidden\">")
         .append("<div style=\"background:#0c4a6e;color:#ffffff;padding:20px 22px\"><div style=\"font-size:19px;font-weight:bold\">")
         .append(esc(schoolName)).append("</div><div style=\"font-size:13px;margin-top:4px\">Daily fee report &middot; ")
         .append(day.format(LONG_DAY)).append("</div></div><div style=\"padding:18px 22px\">");

        if (collected.isEmpty() && cancelled.isEmpty()) {
            h.append("<p style=\"font-size:14px\">No fee was collected and no receipt was cancelled on this day.</p>");
        } else {
            h.append("<table role=\"presentation\" style=\"width:100%;border-collapse:separate;border-spacing:6px\"><tr>");
            summary(h, "Collected", collectedTotal, collected.size(), "#dcfce7", "#14532d");
            summary(h, "Cancelled", cancelledTotal, cancelled.size(), "#fee2e2", "#7f1d1d");
            h.append("</tr></table>");
            modeTotals(h, collected);
            collectedTable(h, collected);
            cancelledTable(h, cancelled);
        }
        h.append("<p style=\"font-size:12px;color:#475569;border-top:1px solid #e2e8f0;padding-top:12px\">")
         .append("Cancelled receipts are not counted in the collected total. Generated automatically at ")
         .append(LocalTime.now().format(DateTimeFormatter.ofPattern("h:mm a", Locale.ENGLISH)))
         .append(".</p></div></div></div>");
        return new Report(subject, h.toString());
    }

    private void summary(StringBuilder h, String label, BigDecimal amount, int receipts, String bg, String fg) {
        h.append("<td style=\"width:50%;background:").append(bg).append(";color:").append(fg)
         .append(";border-radius:8px;padding:12px 14px\"><div style=\"font-size:12px\">").append(label)
         .append("</div><div style=\"font-size:22px;font-weight:bold\">").append(money(amount))
         .append("</div><div style=\"font-size:12px\">").append(receipts).append(receipts == 1 ? " receipt" : " receipts")
         .append("</div></td>");
    }

    private void modeTotals(StringBuilder h, List<FeeSubmission> collected) {
        Map<String, BigDecimal> totals = new TreeMap<>(String.CASE_INSENSITIVE_ORDER);
        for (FeeSubmission f : collected) {
            if (f.getPaymentBreakup() == null || f.getPaymentBreakup().isEmpty()) {
                totals.merge(orOther(f.getPaymentType()), zeroIfNull(f.getPaidAmount()), BigDecimal::add);
            } else {
                for (FeeSubmissionPaymentBreakup p : f.getPaymentBreakup()) {
                    totals.merge(orOther(p.getPaymentMode()), zeroIfNull(p.getAmount()), BigDecimal::add);
                }
            }
        }
        if (totals.isEmpty()) {
            return;
        }
        h.append("<p style=\"font-size:13px;margin:10px 6px\">");
        totals.forEach((mode, amount) -> h.append(esc(mode)).append(": <strong>").append(money(amount)).append("</strong> &nbsp;&nbsp; "));
        h.append("</p>");
    }

    private void collectedTable(StringBuilder h, List<FeeSubmission> rows) {
        if (rows.isEmpty()) {
            return;
        }
        tableStart(h, "Fees collected", "#0c4a6e", "Receipt", "Student", "Class", "Mode", "Collected by", "Amount");
        for (FeeSubmission f : rows.subList(0, Math.min(MAX_ROWS, rows.size()))) {
            row(h, f.getReceiptNo(), studentName(f), className(f), modes(f), userName(f.getCreatedBy()), money(f.getPaidAmount()));
        }
        tableEnd(h, rows.size());
    }

    private void cancelledTable(StringBuilder h, List<FeeSubmission> rows) {
        if (rows.isEmpty()) {
            return;
        }
        tableStart(h, "Cancelled receipts", "#991b1b", "Receipt", "Student", "Class", "Receipt date", "Cancelled by", "Amount");
        for (FeeSubmission f : rows.subList(0, Math.min(MAX_ROWS, rows.size()))) {
            String receiptDate = f.getFeeSubmissionDate() == null ? "-"
                    : new java.sql.Date(f.getFeeSubmissionDate().getTime()).toLocalDate().format(SHORT_DAY);
            row(h, f.getReceiptNo(), studentName(f), className(f), receiptDate, userName(f.getUpdatedBy()), money(f.getPaidAmount()));
        }
        tableEnd(h, rows.size());
    }

    private void tableStart(StringBuilder h, String title, String colour, String... headings) {
        h.append("<h2 style=\"font-size:15px;color:").append(colour).append(";margin:18px 0 8px\">").append(title)
         .append("</h2><table style=\"width:100%;border-collapse:collapse\"><tr>");
        for (String heading : headings) {
            h.append("<th style=\"").append(HEAD).append("\">").append(heading).append("</th>");
        }
        h.append("</tr>");
    }

    private void row(StringBuilder h, String... cells) {
        h.append("<tr>");
        for (String cell : cells) {
            h.append("<td style=\"").append(CELL).append("\">").append(esc(cell)).append("</td>");
        }
        h.append("</tr>");
    }

    private void tableEnd(StringBuilder h, int totalRows) {
        h.append("</table>");
        if (totalRows > MAX_ROWS) {
            h.append("<p style=\"font-size:12px;color:#475569\">").append(totalRows - MAX_ROWS)
             .append(" more receipts are not listed here. The totals include them.</p>");
        }
    }

    private static String studentName(FeeSubmission f) {
        return f.getAcademicStudent().getStudent().getStudentName();
    }

    private static String className(FeeSubmission f) {
        AcademicStudent a = f.getAcademicStudent();
        return a.getGrade().getGradeName() + " " + a.getSection().getSectionName();
    }

    private static String modes(FeeSubmission f) {
        Set<String> modes = new LinkedHashSet<>();
        if (f.getPaymentBreakup() != null) {
            f.getPaymentBreakup().forEach(p -> modes.add(orOther(p.getPaymentMode())));
        }
        return modes.isEmpty() ? orOther(f.getPaymentType()) : String.join(" + ", modes);
    }

    private static String userName(UserEntity user) {
        return user == null ? "-" : user.getDisplayName();
    }

    private boolean isHoliday(Long schoolId, LocalDate day) {
        AcademicYear year = academicyearRepository.findActiveBySchoolId(schoolId);
        if (year == null) {
            return false;
        }
        List<Holiday> holidays = holidayRepository.findAllByAcademicYear_IdAndSchool_IdOrderByIdAsc(year.getId(), schoolId);
        for (Holiday holiday : holidays) {
            LocalDate start = holiday.getHolidayStartDate();
            LocalDate end = holiday.getHolidayEndDate() != null ? holiday.getHolidayEndDate() : start;
            if (start != null && !day.isBefore(start) && !day.isAfter(end)) {
                return true;
            }
        }
        return false;
    }

    private static Date startOf(LocalDate day) {
        return Date.from(day.atStartOfDay(ZoneId.systemDefault()).toInstant());
    }

    private static BigDecimal total(List<FeeSubmission> rows) {
        return rows.stream().map(f -> zeroIfNull(f.getPaidAmount())).reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    private static BigDecimal zeroIfNull(BigDecimal value) {
        return value == null ? BigDecimal.ZERO : value;
    }

    private static String orOther(String mode) {
        return mode == null || mode.isBlank() ? "Other" : mode.trim();
    }

    /** Rupees with Indian digit grouping, for example 1,23,456 (paise shown only when present). */
    static String money(BigDecimal value) {
        BigDecimal v = zeroIfNull(value).setScale(2, RoundingMode.HALF_UP);
        String[] parts = v.abs().toPlainString().split("\\.");
        String digits = parts[0];
        StringBuilder out = new StringBuilder(digits.substring(Math.max(0, digits.length() - 3)));
        for (int end = digits.length() - 3; end > 0; end -= 2) {
            out.insert(0, ",").insert(0, digits.substring(Math.max(0, end - 2), end));
        }
        return (v.signum() < 0 ? "-" : "") + "\u20B9" + out + ("00".equals(parts[1]) ? "" : "." + parts[1]);
    }

    private static String esc(String text) {
        return text == null ? "-" : HtmlUtils.htmlEscape(text, "UTF-8");
    }
}
