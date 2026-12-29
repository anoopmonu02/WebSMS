package com.smsweb.sms.services.exam;

import com.smsweb.sms.models.admin.SystemConfig;
import com.smsweb.sms.models.exam.ExamPrintText;
import com.smsweb.sms.repositories.admin.SchoolRepository;
import com.smsweb.sms.repositories.admin.SystemConfigRepository;
import com.smsweb.sms.repositories.exam.ExamPrintTextRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Set;

/**
 * Exam settings per branch: short values in system_config as EXAM_<KEY>_<schoolId>, long texts in
 * exam_print_text. The school id always comes from the login session.
 */
@Service
public class ExamSettingsService {

    private static final String ATTENDANCE_MODE = "EXAM_ATTENDANCE_MODE_";
    private static final String ATTENDANCE_MONTHS = "EXAM_ATTENDANCE_MONTHS_";
    private static final String SIGN_LABELS = "EXAM_SIGN_LABELS_";
    private static final String LOCAL_LABEL = "EXAM_LOCAL_LABEL_";
    private static final String RANK_TOP_N = "EXAM_RANK_TOP_N_";
    private static final String PASS_PERCENT = "EXAM_DEFAULT_PASS_PERCENT_";
    private static final String DESK_SLIPS = "EXAM_DESK_SLIPS_PER_PAGE_";
    private static final String ADMIT_PER_PAGE = "EXAM_ADMIT_PER_PAGE_";
    private static final String ROLL_WORDS = "EXAM_ROLL_WORDS_LANG_";
    private static final String ADMIT_DATES = "EXAM_ADMIT_SHOW_DATES_";

    public static final List<String> MONTHS = List.of("JAN", "FEB", "MAR", "APR", "MAY", "JUN",
            "JUL", "AUG", "SEP", "OCT", "NOV", "DEC");
    private static final Set<String> ATTENDANCE_MODES = Set.of("MONTHLY", "TOTAL", "PERCENT", "NONE");
    private static final int MAX_SIGN_LABELS = 4;
    private static final int MAX_NOTE = 4000;

    private final SystemConfigRepository config;
    private final ExamPrintTextRepository texts;
    private final SchoolRepository schools;

    public ExamSettingsService(SystemConfigRepository config, ExamPrintTextRepository texts, SchoolRepository schools) {
        this.config = config;
        this.texts = texts;
        this.schools = schools;
    }

    @Transactional(readOnly = true)
    public ExamSettings load(Long schoolId) {
        ExamSettings s = new ExamSettings();
        s.setAttendanceMode(read(ATTENDANCE_MODE + schoolId, s.getAttendanceMode()));
        String[] months = read(ATTENDANCE_MONTHS + schoolId, "").split("-");
        if (months.length == 2) {
            s.setAttendanceFrom(months[0]);
            s.setAttendanceTo(months[1]);
        }
        String labels = read(SIGN_LABELS + schoolId, "");
        if (!labels.isEmpty()) {
            s.setSignLabels(new ArrayList<>(Arrays.asList(labels.split("\\|"))));
        }
        s.setLocalLabel(read(LOCAL_LABEL + schoolId, s.getLocalLabel()));
        s.setRankTopN(read(RANK_TOP_N + schoolId, s.getRankTopN()));
        s.setPassPercent(read(PASS_PERCENT + schoolId, s.getPassPercent()));
        s.setDeskSlipsPerPage(read(DESK_SLIPS + schoolId, s.getDeskSlipsPerPage()));
        s.setAdmitPerPage(read(ADMIT_PER_PAGE + schoolId, s.getAdmitPerPage()));
        s.setRollWordsLang(read(ROLL_WORDS + schoolId, s.getRollWordsLang()));
        s.setAdmitShowDates("true".equals(read(ADMIT_DATES + schoolId, "false")));
        s.setMarksheetNote(note(schoolId, ExamPrintText.MARKSHEET_NOTE));
        s.setAdmitCardNote(note(schoolId, ExamPrintText.ADMIT_CARD_NOTE));
        return s;
    }

    /** Checks every value first, so nothing is saved when one of them is wrong. */
    @Transactional
    public void save(Long schoolId, ExamSettings s) {
        String mode = oneOf(s.getAttendanceMode(), ATTENDANCE_MODES, "Attendance on report card");
        String from = text(s.getAttendanceFrom());
        String to = text(s.getAttendanceTo());
        if (from.isEmpty() != to.isEmpty()) {
            throw new IllegalArgumentException("Choose both attendance months, or keep both automatic.");
        }
        if (!from.isEmpty() && !(MONTHS.contains(from) && MONTHS.contains(to))) {
            throw new IllegalArgumentException("Choose valid attendance months.");
        }
        List<String> labels = new ArrayList<>();
        for (String label : s.getSignLabels() == null ? List.<String>of() : s.getSignLabels()) {
            String value = ExamText.optional(label, "Signature label", 50);
            if (value != null) {
                if (value.contains("|")) {
                    throw new IllegalArgumentException("Signature labels cannot contain the | sign.");
                }
                labels.add(value);
            }
        }
        if (labels.isEmpty() || labels.size() > MAX_SIGN_LABELS) {
            throw new IllegalArgumentException("Enter one to four signature labels.");
        }
        String localLabel = ExamText.required(s.getLocalLabel(), "Local language label", 50);
        int rankTopN = wholeNumber(s.getRankTopN(), 0, 1000, "Rank up to");
        BigDecimal pass = percent(s.getPassPercent());
        String deskSlips = oneOf(s.getDeskSlipsPerPage(), Set.of("4", "6", "8"), "Desk slips per page");
        String admit = oneOf(s.getAdmitPerPage(), Set.of("2", "4"), "Admit cards per page");
        String rollWords = oneOf(s.getRollWordsLang(), Set.of("HI", "EN"), "Roll number in words");
        String marksheetNote = ExamText.optional(s.getMarksheetNote(), "Marksheet note", MAX_NOTE);
        String admitNote = ExamText.optional(s.getAdmitCardNote(), "Admit card note", MAX_NOTE);

        write(ATTENDANCE_MODE + schoolId, mode, schoolId);
        write(ATTENDANCE_MONTHS + schoolId, from.isEmpty() ? null : from + "-" + to, schoolId);
        write(SIGN_LABELS + schoolId, String.join("|", labels), schoolId);
        write(LOCAL_LABEL + schoolId, localLabel, schoolId);
        write(RANK_TOP_N + schoolId, String.valueOf(rankTopN), schoolId);
        write(PASS_PERCENT + schoolId, pass.stripTrailingZeros().toPlainString(), schoolId);
        write(DESK_SLIPS + schoolId, deskSlips, schoolId);
        write(ADMIT_PER_PAGE + schoolId, admit, schoolId);
        write(ROLL_WORDS + schoolId, rollWords, schoolId);
        write(ADMIT_DATES + schoolId, String.valueOf(s.isAdmitShowDates()), schoolId);
        saveNote(schoolId, ExamPrintText.MARKSHEET_NOTE, marksheetNote);
        saveNote(schoolId, ExamPrintText.ADMIT_CARD_NOTE, admitNote);
    }

    private String read(String key, String fallback) {
        return config.findById(key).map(SystemConfig::getConfigValue).filter(v -> !v.isBlank()).orElse(fallback);
    }

    /** A null value removes the setting, so the default applies again. */
    private void write(String key, String value, Long schoolId) {
        if (value == null) {
            config.findById(key).ifPresent(config::delete);
            return;
        }
        SystemConfig entry = config.findById(key).orElseGet(() -> {
            SystemConfig c = new SystemConfig();
            c.setConfigName(key);
            c.setSchoolIds(String.valueOf(schoolId));
            c.setDescription("Examination setting");
            return c;
        });
        entry.setConfigValue(value);
        config.save(entry);
    }

    private String note(Long schoolId, String type) {
        return texts.findBySchool_IdAndTextTypeAndExamDetailsIdIsNullOrderById(schoolId, type).stream()
                .findFirst().map(ExamPrintText::getBody).orElse("");
    }

    private void saveNote(Long schoolId, String type, String body) {
        List<ExamPrintText> saved = texts.findBySchool_IdAndTextTypeAndExamDetailsIdIsNullOrderById(schoolId, type);
        if (body == null) {
            texts.deleteAll(saved);
            return;
        }
        ExamPrintText row = saved.isEmpty() ? new ExamPrintText() : saved.get(0);
        if (saved.isEmpty()) {
            row.setSchool(schools.getReferenceById(schoolId));
            row.setTextType(type);
        }
        row.setBody(body);
        texts.save(row);
    }

    private static String text(String value) {
        return value == null ? "" : value.trim();
    }

    private static String oneOf(String value, Set<String> allowed, String field) {
        String v = text(value);
        if (!allowed.contains(v)) {
            throw new IllegalArgumentException("Choose a value for " + field + ".");
        }
        return v;
    }

    private static int wholeNumber(String value, int min, int max, String field) {
        try {
            int number = Integer.parseInt(text(value));
            if (number >= min && number <= max) {
                return number;
            }
        } catch (NumberFormatException ignored) {
            // falls through to the message below
        }
        throw new IllegalArgumentException(field + " must be a whole number from " + min + " to " + max + ".");
    }

    private static BigDecimal percent(String value) {
        try {
            BigDecimal number = new BigDecimal(text(value));
            if (number.signum() >= 0 && number.compareTo(BigDecimal.valueOf(100)) <= 0 && number.scale() <= 2) {
                return number;
            }
        } catch (NumberFormatException ignored) {
            // falls through to the message below
        }
        throw new IllegalArgumentException("Pass percent must be a number from 0 to 100.");
    }
}
