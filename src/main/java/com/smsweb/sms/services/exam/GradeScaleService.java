package com.smsweb.sms.services.exam;

import com.smsweb.sms.models.admin.School;
import com.smsweb.sms.models.exam.GradeScale;
import com.smsweb.sms.models.exam.GradeScaleBand;
import com.smsweb.sms.repositories.exam.GradeScaleRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
public class GradeScaleService {
    private final GradeScaleRepository repository;

    public GradeScaleService(GradeScaleRepository repository) {
        this.repository = repository;
    }

    public List<GradeScale> getAll(School school) {
        return repository.findDistinctBySchool_IdOrderByScaleTypeAscScaleNameAsc(school.getId());
    }

    public GradeScale get(Long id, School school) {
        return repository.findByIdAndSchool_Id(id, school.getId())
                .orElseThrow(() -> new IllegalArgumentException("Scale not found."));
    }

    /** Creates a scale when id is null, otherwise updates it and replaces its bands. */
    @Transactional
    public GradeScale save(Long id, GradeScaleForm form, School school) {
        String name = ExamText.required(form.getScaleName(), "Scale name", 100);
        if (form.getScaleType() == null) {
            throw new IllegalArgumentException("Choose Grade or Division.");
        }
        List<BandInput> bands = BandRules.validate(form.getScaleType(), form.getBands());

        GradeScale scale = id == null ? new GradeScale() : get(id, school);
        if (id == null) {
            scale.setSchool(school);
        }
        scale.setScaleName(name);
        scale.setScaleType(form.getScaleType());
        scale.setActive(true); // no status on screen, so a saved row is always usable
        scale.getBands().clear();
        int order = 1;
        for (BandInput input : bands) {
            GradeScaleBand band = new GradeScaleBand();
            band.setGradeScale(scale);
            band.setGradeLabel(input.getGradeLabel().trim());
            band.setLocalLabel(ExamText.optional(input.getLocalLabel(), "Local label", 50));
            band.setMinPercent(input.getMinPercent());
            band.setMaxPercent(input.getMaxPercent());
            band.setRemark(ExamText.optional(input.getRemark(), "Remark", 100));
            band.setSortOrder(order++);
            scale.getBands().add(band);
        }
        return repository.saveAndFlush(scale);
    }

    @Transactional
    public void delete(Long id, School school) {
        repository.delete(get(id, school));
        repository.flush();
    }
}
