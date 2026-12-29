package com.smsweb.sms.services.exam;

import com.smsweb.sms.models.exam.ScaleType;
import lombok.Data;

import java.util.ArrayList;
import java.util.List;

@Data
public class GradeScaleForm {
    private String scaleName;
    private ScaleType scaleType = ScaleType.GRADE;
    private boolean active = true;
    private List<BandInput> bands = new ArrayList<>();
}
