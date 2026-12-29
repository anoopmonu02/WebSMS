package com.smsweb.sms.services.exam;

import lombok.Getter;
import lombok.Setter;

import java.util.ArrayList;
import java.util.List;

/** The App Config > Examination settings of one branch. The values here are the defaults. */
@Getter
@Setter
public class ExamSettings {
    private String attendanceMode = "PERCENT";
    /** First and last month (JAN..DEC) counted; both empty = session start to the exam month. */
    private String attendanceFrom = "";
    private String attendanceTo = "";
    private List<String> signLabels = new ArrayList<>(List.of("Guardian", "Class Teacher", "Principal"));
    private String localLabel = "Hindi Name";
    private String rankTopN = "10";
    private String passPercent = "33";
    private String deskSlipsPerPage = "8";
    private String admitPerPage = "4";
    private String rollWordsLang = "HI";
    private boolean admitShowDates;
    private String marksheetNote = "";
    private String admitCardNote = "";
}
