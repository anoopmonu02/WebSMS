package com.smsweb.sms.services.exam;

import com.smsweb.sms.models.admin.ExamDetails;
import com.smsweb.sms.models.exam.*;
import com.smsweb.sms.repositories.exam.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;

/** Class exam setup: one per exam, class and medium. Always limited to the branch of the login. */
@Service
public class ClassSetupService {
    private final ExamClassSchemeRepository schemes;
    private final SubjectRepository subjects;
    private final ExamPartRepository parts;
    private final GradeScaleRepository scales;
    private final ExamWingRepository wings;
    private final ExamSettingsService settings;
    private final ExamLookup lookup;
    private final ExamMarkRepository marks;
    private final ExamMarkSheetRepository markSheets;

    public ClassSetupService(ExamClassSchemeRepository schemes, SubjectRepository subjects, ExamPartRepository parts,
                             GradeScaleRepository scales, ExamWingRepository wings, ExamSettingsService settings,
                             ExamLookup lookup, ExamMarkRepository marks, ExamMarkSheetRepository markSheets) {
        this.marks = marks;
        this.markSheets = markSheets;
        this.schemes = schemes;
        this.subjects = subjects;
        this.parts = parts;
        this.scales = scales;
        this.wings = wings;
        this.settings = settings;
        this.lookup = lookup;
    }

    public record SavedSetup(Long id, Long examId, Long gradeId, Long mediumId, String label, int subjectCount) {
    }

    /** All saved setups of the branch, newest session first. Used by the overview and by "Copy from". */
    @Transactional(readOnly = true)
    public List<SavedSetup> saved(Long schoolId) {
        return schemes.findByExamDetails_School_Id(schoolId).stream()
                .sorted(Comparator.<ExamClassScheme, Long>comparing(s -> s.getExamDetails().getAcademicYear().getId())
                        .reversed()
                        .thenComparing(s -> s.getExamDetails().getExamStartDate())
                        .thenComparing(s -> s.getGrade().getId())
                        .thenComparing(s -> s.getMedium().getId()))
                .map(s -> new SavedSetup(s.getId(), s.getExamDetails().getId(), s.getGrade().getId(), s.getMedium().getId(),
                        s.getExamDetails().getExamination().getExaminationName() + " "
                                + s.getExamDetails().getAcademicYear().getSessionFormat() + " \u00b7 "
                                + ExamText.classLabel(s.getGrade().getGradeName()) + " \u00b7 " + s.getMedium().getMediumName() + " medium",
                        s.getSubjects().size()))
                .toList();
    }

    @Transactional(readOnly = true)
    public Optional<SetupData> find(ExamDetails exam, Long gradeId, Long mediumId) {
        return schemes.findByExamDetails_IdAndGrade_IdAndMedium_Id(exam.getId(), gradeId, mediumId).map(this::toData);
    }

    /** A saved setup of this branch (any session), to copy into the screen. */
    @Transactional(readOnly = true)
    public SetupData copySource(Long schemeId, Long schoolId) {
        return schemes.findById(schemeId)
                .filter(s -> s.getExamDetails().getSchool().getId().equals(schoolId))
                .map(this::toData)
                .orElseThrow(() -> new IllegalArgumentException("Setup not found."));
    }

    /** An empty setup filled with the branch defaults. */
    @Transactional(readOnly = true)
    public SetupData blank(Long schoolId, Long gradeId) {
        ExamSettings defaults = settings.load(schoolId);
        RollNoOrder order = wings.findDistinctBySchool_IdOrderBySortOrderAscWingNameAsc(schoolId).stream()
                .filter(w -> w.getClasses().stream().anyMatch(c -> c.getGrade().getId().equals(gradeId)))
                .map(ExamWing::getRollNoOrder).findFirst().orElse(RollNoOrder.SECTION_SR_NO);
        int rank = Integer.parseInt(defaults.getRankTopN());
        return new SetupData(null, null, new java.math.BigDecimal(defaults.getPassPercent()), rank == 0 ? null : rank,
                null, order.name(), List.of(), List.of());
    }

    @Transactional
    public void save(ExamDetails exam, Long gradeId, Long mediumId, SetupData data) {
        Long schoolId = exam.getSchool().getId();
        Map<Long, Subject> subjectMap = subjects.findAll().stream()
                .collect(Collectors.toMap(Subject::getId, Function.identity()));
        Map<Long, ExamPart> partMap = parts.findAll().stream()
                .collect(Collectors.toMap(ExamPart::getId, Function.identity()));
        Map<Long, SetupRules.SubjectInfo> info = new HashMap<>();
        subjectMap.forEach((id, s) -> info.put(id, new SetupRules.SubjectInfo(s.getSubjectName(), s.getResultType())));
        SetupRules.check(data, info, partMap.keySet());

        ExamClassScheme scheme = schemes.findByExamDetails_IdAndGrade_IdAndMedium_Id(exam.getId(), gradeId, mediumId)
                .orElseGet(() -> {
                    ExamClassScheme s = new ExamClassScheme();
                    s.setExamDetails(exam);
                    s.setGrade(lookup.grade(gradeId));
                    s.setMedium(lookup.medium(mediumId));
                    return s;
                });
        scheme.setGradeScale(scale(data.gradeScaleId(), ScaleType.GRADE, schoolId));
        scheme.setDivisionScale(scale(data.divisionScaleId(), ScaleType.DIVISION, schoolId));
        scheme.setPassPercent(data.passPercent());
        scheme.setRankTopN(data.rankTopN());
        scheme.setRollNoStart(data.rollNoStart());
        scheme.setRollNoOrder("SECTION_NAME".equals(data.rollNoOrder()) ? RollNoOrder.SECTION_NAME : RollNoOrder.SECTION_SR_NO);

        /*
         * Rows are changed where they are, never deleted and added again: entered marks point at them.
         * Removals are flushed first so that a new row cannot clash with one that is going away.
         */
        Map<Long, ExamClassSubject> oldSubjects = new HashMap<>();
        scheme.getSubjects().forEach(i -> oldSubjects.put(i.getSubject().getId(), i));
        Set<Long> wantedSubjects = data.subjects().stream().map(SetupData.SubjectRow::subjectId)
                .collect(Collectors.toSet());
        for (ExamClassSubject old : List.copyOf(scheme.getSubjects())) {
            if (!wantedSubjects.contains(old.getSubject().getId())) {
                if (old.getId() != null && marks.existsByClassSubject_Id(old.getId())) {
                    fail(old.getSubject().getSubjectName() + " has marks entered, so it cannot be removed.");
                }
                scheme.getSubjects().remove(old);
                oldSubjects.remove(old.getSubject().getId());
            }
        }

        Map<String, ExamElectiveGroup> oldGroups = new HashMap<>();
        scheme.getGroups().forEach(g -> oldGroups.put(g.getGroupCode(), g));
        Map<String, ExamElectiveGroup> groups = new HashMap<>();
        Set<String> codes = new HashSet<>();
        List<ExamElectiveGroup> freshGroups = new ArrayList<>();
        Set<ExamElectiveGroup> keptGroups = new HashSet<>();
        for (SetupData.Group row : data.groups() == null ? List.<SetupData.Group>of() : data.groups()) {
            String code = code(row, codes);
            ExamElectiveGroup group = oldGroups.get(code);
            if (group == null) {
                group = new ExamElectiveGroup();
                group.setScheme(scheme);
                group.setGroupCode(code);
                freshGroups.add(group);
            } else {
                keptGroups.add(group);
            }
            group.setGroupName(row.name().trim());
            group.setChooseCount(row.chooseCount());
            groups.put(row.key(), group);
        }
        oldSubjects.values().forEach(i -> i.setElectiveGroup(null));
        scheme.getGroups().removeIf(g -> !keptGroups.contains(g));
        if (scheme.getId() != null) {
            schemes.flush();
        }
        scheme.getGroups().addAll(freshGroups);

        int order = 0;
        for (SetupData.SubjectRow row : data.subjects()) {
            Subject subject = subjectMap.get(row.subjectId());
            boolean graded = subject.getResultType() == ResultType.GRADE;
            ExamClassSubject item = oldSubjects.get(subject.getId());
            boolean fresh = item == null;
            if (fresh) {
                item = new ExamClassSubject();
                item.setScheme(scheme);
                item.setSubject(subject);
            }
            GradeEntry entry = graded ? GradeEntry.valueOf(row.gradeEntry()) : null;
            if (!fresh && item.getGradeEntry() != entry && marks.existsByClassSubject_Id(item.getId())) {
                fail(subject.getSubjectName() + " has marks entered, so the way its grade is entered cannot change.");
            }
            item.setSortOrder(order++);
            item.setOptional(row.optional());
            item.setElectiveGroup(row.optional() ? groups.get(row.groupKey()) : null);
            item.setCountsInTotal(!graded && row.countsInTotal());
            item.setCountsForResult(row.countsForResult());
            item.setPassMarks(graded ? null : row.passMarks());
            item.setGradeEntry(entry);
            item.setGradeScale(graded ? scale(row.gradeScaleId(), ScaleType.GRADE, schoolId) : null);
            boolean added = mergeParts(item, !graded || entry == GradeEntry.FROM_MARKS ? row.parts() : List.of(),
                    partMap, graded);
            if (fresh) {
                scheme.getSubjects().add(item);
            } else if (added) {
                /* A new paper or question has no marks yet, so submitted sheets go back to draft. */
                markSheets.findByClassSubject_Id(item.getId()).forEach(s -> {
                    s.setStatus("DRAFT");
                    s.setVersion(s.getVersion() + 1);
                });
            }
        }
        schemes.saveAndFlush(scheme);
    }

    @Transactional
    public void delete(ExamDetails exam, Long gradeId, Long mediumId) {
        ExamClassScheme scheme = schemes.findByExamDetails_IdAndGrade_IdAndMedium_Id(exam.getId(), gradeId, mediumId)
                .orElseThrow(() -> new IllegalArgumentException("There is no saved setup to delete."));
        if (marks.existsByClassSubject_Scheme_Id(scheme.getId())) {
            fail("Marks are entered for this grade, so its setup cannot be deleted.");
        }
        scheme.getSubjects().clear();
        schemes.flush();
        schemes.delete(scheme);
        schemes.flush();
    }

    /** Brings a subject's papers to the wanted list; true if a paper or question was added. */
    private boolean mergeParts(ExamClassSubject item, List<SetupData.Part> wanted, Map<Long, ExamPart> partMap,
                               boolean graded) {
        boolean added = false;
        String subject = item.getSubject().getSubjectName();
        Map<Long, ExamClassSubjectPart> old = new HashMap<>();
        item.getParts().forEach(p -> old.put(p.getExamPart().getId(), p));
        Set<Long> ids = wanted.stream().map(SetupData.Part::partId).collect(Collectors.toSet());
        for (ExamClassSubjectPart part : List.copyOf(item.getParts())) {
            if (!ids.contains(part.getExamPart().getId())) {
                if (part.getId() != null && marks.existsByPart_Id(part.getId())) {
                    fail(subject + ": " + part.getExamPart().getPartName() + " has marks entered, so it cannot be removed.");
                }
                item.getParts().remove(part);
                old.remove(part.getExamPart().getId());
            }
        }
        int order = 0;
        for (SetupData.Part source : wanted) {
            ExamClassSubjectPart part = old.get(source.partId());
            EntryMode mode = EntryMode.valueOf(source.entryMode());
            if (part == null) {
                part = new ExamClassSubjectPart();
                part.setClassSubject(item);
                part.setExamPart(partMap.get(source.partId()));
                item.getParts().add(part);
                added = true;
            } else {
                String paper = subject + ": " + part.getExamPart().getPartName();
                if (marks.existsByPart_Id(part.getId())) {
                    if (part.getEntryMode() != mode) {
                        fail(paper + " has marks entered, so the way they are entered cannot change.");
                    }
                    BigDecimal highest = mode == EntryMode.TOTAL ? marks.highestOfPart(part.getId()) : null;
                    if (highest != null && highest.compareTo(source.maxMarks()) > 0) {
                        fail(paper + " already has " + highest.stripTrailingZeros().toPlainString()
                                + " marks entered, more than the new maximum.");
                    }
                    if (!source.allowHalfMarks() && marks.fractionsOfPart(part.getId()) > 0) {
                        fail(paper + " already has half marks entered.");
                    }
                }
            }
            part.setMaxMarks(source.maxMarks());
            part.setPassMarks(graded ? null : source.passMarks());
            part.setEntryMode(mode);
            part.setAllowHalfMarks(source.allowHalfMarks());
            part.setSortOrder(order++);
            added |= mergeComponents(part, mode == EntryMode.COMPONENTS ? source.components() : List.of(), subject);
        }
        return added;
    }

    /** Questions are matched by name first, then by position, so renaming one keeps its marks. */
    private boolean mergeComponents(ExamClassSubjectPart part, List<SetupData.Component> wanted, String subject) {
        List<ExamSubjectComponent> left = new ArrayList<>(part.getComponents());
        ExamSubjectComponent[] match = new ExamSubjectComponent[wanted.size()];
        for (int i = 0; i < wanted.size(); i++) {
            String label = wanted.get(i).label().trim();
            for (ExamSubjectComponent c : left) {
                if (c.getLabel().equalsIgnoreCase(label)) {
                    match[i] = c;
                    left.remove(c);
                    break;
                }
            }
        }
        for (int i = 0; i < wanted.size(); i++) {
            if (match[i] == null) {
                for (ExamSubjectComponent c : left) {
                    if (c.getSortOrder() == i) {
                        match[i] = c;
                        left.remove(c);
                        break;
                    }
                }
            }
        }
        for (ExamSubjectComponent gone : left) {
            if (gone.getId() != null && marks.existsByComponent_Id(gone.getId())) {
                fail(subject + ": " + gone.getLabel() + " has marks entered, so it cannot be removed.");
            }
            part.getComponents().remove(gone);
        }
        boolean added = false;
        for (int i = 0; i < wanted.size(); i++) {
            SetupData.Component source = wanted.get(i);
            ExamSubjectComponent component = match[i];
            if (component == null) {
                component = new ExamSubjectComponent();
                component.setPart(part);
                part.getComponents().add(component);
                added = true;
            } else if (component.getId() != null) {
                BigDecimal highest = marks.highestOfComponent(component.getId());
                if (highest != null && highest.compareTo(source.maxMarks()) > 0) {
                    fail(subject + ": " + component.getLabel() + " already has "
                            + highest.stripTrailingZeros().toPlainString() + " marks entered, more than the new maximum.");
                }
            }
            component.setLabel(source.label().trim());
            component.setMaxMarks(source.maxMarks());
            component.setSortOrder(i);
        }
        return added;
    }

    private static void fail(String message) {
        throw new IllegalArgumentException(message);
    }

    /** A group keeps its code; a new one gets it from its name (student choices are matched by this code). */
    private static String code(SetupData.Group row, Set<String> used) {
        String base = row.code() != null && !row.code().isBlank() ? row.code().trim()
                : row.name().trim().toUpperCase(Locale.ROOT).replaceAll("[^\\p{L}\\p{M}\\p{N}]+", "_");
        base = base.length() > 26 ? base.substring(0, 26) : base;
        String code = base;
        for (int i = 2; !used.add(code); i++) {
            code = base + "_" + i;
        }
        return code;
    }

    private GradeScale scale(Long id, ScaleType type, Long schoolId) {
        if (id == null) {
            return null;
        }
        return scales.findByIdAndSchool_Id(id, schoolId).filter(s -> s.getScaleType() == type)
                .orElseThrow(() -> new IllegalArgumentException("Choose a valid scale."));
    }

    private SetupData toData(ExamClassScheme s) {
        List<SetupData.Group> groups = s.getGroups().stream()
                .map(g -> new SetupData.Group(g.getGroupCode(), g.getGroupCode(), g.getGroupName(), g.getChooseCount()))
                .toList();
        List<SetupData.SubjectRow> rows = s.getSubjects().stream()
                .map(i -> new SetupData.SubjectRow(i.getSubject().getId(), i.isOptional(),
                        i.getElectiveGroup() == null ? null : i.getElectiveGroup().getGroupCode(),
                        i.isCountsInTotal(), i.isCountsForResult(), i.getPassMarks(),
                        i.getGradeEntry() == null ? null : i.getGradeEntry().name(),
                        i.getGradeScale() == null ? null : i.getGradeScale().getId(),
                        i.getParts().stream().map(p -> new SetupData.Part(p.getExamPart().getId(), p.getMaxMarks(),
                                p.getPassMarks(), p.getEntryMode().name(), p.isAllowHalfMarks(),
                                p.getComponents().stream()
                                        .map(c -> new SetupData.Component(c.getLabel(), c.getMaxMarks()))
                                        .toList())).toList()))
                .toList();
        return new SetupData(s.getGradeScale() == null ? null : s.getGradeScale().getId(),
                s.getDivisionScale() == null ? null : s.getDivisionScale().getId(),
                s.getPassPercent(), s.getRankTopN(), s.getRollNoStart(), s.getRollNoOrder().name(), groups, rows);
    }
}
