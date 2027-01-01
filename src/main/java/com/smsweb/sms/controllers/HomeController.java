package com.smsweb.sms.controllers;

import org.springframework.security.core.GrantedAuthority;
import com.smsweb.sms.services.exam.ExamDashboardService;
import com.smsweb.sms.config.AcademicYearHolder;
import com.smsweb.sms.config.SchoolHolder;
import com.smsweb.sms.models.admin.AcademicYear;
import com.smsweb.sms.models.admin.Holiday;
import com.smsweb.sms.models.admin.School;
import com.smsweb.sms.services.Employee.EmployeeService;
import com.smsweb.sms.services.admin.AcademicyearService;
import com.smsweb.sms.services.admin.HolidayService;
import com.smsweb.sms.services.admin.SchoolService;
import com.smsweb.sms.services.fees.FeeSubmissionService;
import com.smsweb.sms.services.grievance.GrievanceService;
import com.smsweb.sms.services.student.StudentService;
import jakarta.servlet.http.HttpSession;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Map;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
@Controller
public class HomeController extends BaseController {
    private static final Logger log = LoggerFactory.getLogger(HomeController.class);


    private final HttpSession session;
    private final AcademicyearService academicyearService;
    private final SchoolService schoolService;
    private final AcademicYearHolder academicYearHolder;
    private final SchoolHolder schoolHolder;
    private final HolidayService holidayService;
    private final StudentService studentService;
    private final EmployeeService employeeService;
    private final FeeSubmissionService feeSubmissionService;
    private final GrievanceService grievanceService;
    private final ExamDashboardService examDashboardService;

    public HomeController(HttpSession httpSession, AcademicyearService academicyearService, SchoolService schoolService, AcademicYearHolder academicYearHolder, SchoolHolder schoolHolder, HolidayService holidayService, StudentService studentService, EmployeeService employeeService, FeeSubmissionService feeSubmissionService, GrievanceService grievanceService, ExamDashboardService examDashboardService) {
        this.session = httpSession;
        this.academicyearService = academicyearService;
        this.schoolService = schoolService;
        this.academicYearHolder = academicYearHolder;
        this.schoolHolder = schoolHolder;
        this.holidayService = holidayService;
        this.studentService = studentService;
        this.employeeService = employeeService;
        this.feeSubmissionService = feeSubmissionService;
        this.grievanceService = grievanceService;
        this.examDashboardService = examDashboardService;
    }

    @GetMapping("/dashboard")
    @PreAuthorize("hasAnyRole('ROLE_ADMIN','ROLE_SUPERADMIN','ROLE_TEACHER','ROLE_ACCOUNTENT','ROLE_STAFF')")
    public String index(HttpSession session, Model model){
        log.info("Inside index");
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        boolean isSuperAdmin = auth.getAuthorities().stream()
                .anyMatch(a -> a.getAuthority().equals("ROLE_SUPERADMIN"));
        if(isSuperAdmin){
            model.addAttribute("isSuperAdmin", true);
        }
        else{
            School school = (School) session.getAttribute("school");
            AcademicYear academicYear = (AcademicYear)session.getAttribute("activeAcademicYear");
            // Defensive — BaseController's setSchoolInModel()/setAcademicYearInModel()
            // (this class now extends it) already try to re-resolve these from the logged-in
            // employee's profile before this method body runs, so this should be rare. But a
            // raw NPE here used to take the whole Dashboard down (e.g. right after a server
            // restart wipes in-memory HttpSessions, or a genuinely orphaned account with no
            // Employee record) — send them back to login instead of a stack trace.
            if (school == null || academicYear == null) {
                log.warn("Dashboard load with missing school/academicYear in session (school={}, academicYear={}) — redirecting to login",
                        school != null, academicYear != null);
                return "redirect:/login";
            }
            model.addAttribute("isSuperAdmin", false);
            model.addAttribute("school", school);
            model.addAttribute("showDashboardStats", school.isShowDashboardStats());
        /*schoolHolder.setCurrentSchool(school);
        academicYearHolder.setCurrentAcademicYear(academicyearService.getCurrentAcademicYear(school.getId()));*/

            //fetching holidays & Events
            List<Holiday> holidayList = holidayService.getAllHolidayStartsFromToday(academicYear.getId(), school.getId());
            model.addAttribute("holidays", holidayList);
            model.addAttribute("isHoliDays", !holidayList.isEmpty());

            //fetching total students
            int totalStudents = studentService.getAllStudentsCount(school.getId(), academicYear.getId());
            model.addAttribute("totalStudents", totalStudents>0? totalStudents:0);

        /*int deleteStudents = studentService.getAllInactiveStudentsCount(school.getId(), academicYear.getId());
        model.addAttribute("deleteStudents", deleteStudents>0?deleteStudents:0);

        int totalEmployees = employeeService.getAllActiveEmployeesCount(school.getId());
        model.addAttribute("totalEmployees", totalEmployees>0?totalEmployees:0);*/

            //Fetch Grade-wise absent student list
            //List<Map<String, Object>> attendanceList = studentService.getAttendanceDetailsCollectedByClass(school.getId(), academicYear.getId());
            List<Map<String, Object>> attendanceList = studentService.getAbsentSummaryGradewise(school.getId(), academicYear.getId());

            int totalPresentCount = 0;
            for (Map<String, Object> summary : attendanceList) {
                Object absentObj = summary.get("presentSummaryCount");
                if (absentObj != null) {
                    totalPresentCount += ((Number) absentObj).intValue();
                }
            }
            List chunks = new ArrayList();
            for(int i=0;i< attendanceList.size();i+=5){
                chunks.add(attendanceList.subList(i, Math.min(i+5, attendanceList.size())));
            }
            model.addAttribute("attendances", attendanceList);
            model.addAttribute("isAttendance", !attendanceList.isEmpty());
            int preferredColumns = (attendanceList.size()+5-1)/5;
            model.addAttribute("preferredColumns", preferredColumns);
            model.addAttribute("recordsPerColumns", 5);
            model.addAttribute("chunks", chunks);
            int totalAbsent = totalStudents - totalPresentCount;
            model.addAttribute("totalAbsent",totalAbsent);
            model.addAttribute("totalPresent",totalPresentCount);


            //Fetch Upcoming Events

            //Fetch Aadhaar & SR details of students for chart
            //count of - Total Aadhaar/No Aadhaar, total absent gender-wise, Total SR/No SR, Gender Ratio
            Map chartDataMap = studentService.getPieChartData(school.getId(), academicYear.getId(), totalStudents);
            model.addAttribute("totalGirlsCount", chartDataMap.get("totalGirlsCount"));
            model.addAttribute("totalBoysCount", chartDataMap.get("totalBoysCount"));
            model.addAttribute("totalNPCount", chartDataMap.get("totalNPCount"));
            model.addAttribute("totalAadhaar", chartDataMap.get("totalAadhaarCount"));
            model.addAttribute("totalSR", chartDataMap.get("totalSRCount"));

            model.addAttribute("totalGirlsAbsentCount", chartDataMap.get("totalGirlsAbsent"));
            model.addAttribute("totalBoysAbsentCount", chartDataMap.get("totalBoysAbsent"));
            model.addAttribute("totalNPAbsentCount", chartDataMap.get("totalNPAbsent"));

            //Fetch upcoming birthdays
            List<String[]> stuDobList = studentService.getComingBirthDays(school.getId(), academicYear.getId());
            List<String[]> empDobList = employeeService.getComingBirthDays(school.getId(), academicYear.getId());
            List<String[]> combinedList = new ArrayList<>();
            combinedList.addAll(stuDobList);
            combinedList.addAll(empDobList);
            model.addAttribute("studentsDobUpcoming", combinedList);
            model.addAttribute("isStudentsDobUpcoming", !combinedList.isEmpty());
            //Fetch month-wise collection

            //Fetch attendance trend (last 7 days) and birthday month distribution for charts
            Map<String, Object> attendanceTrend = studentService.getAttendanceTrend7Days(school.getId(), academicYear.getId());
            model.addAttribute("attendanceTrendLabels", attendanceTrend.get("labels"));
            model.addAttribute("attendanceTrendBoys", attendanceTrend.get("boys"));
            model.addAttribute("attendanceTrendGirls", attendanceTrend.get("girls"));
            int[] bdDist = studentService.getBirthdayMonthDistribution(school.getId(), academicYear.getId());
            model.addAttribute("birthdayMonthDist", bdDist);

            //Fetch fee submitted today
            BigDecimal totalFeeSubmittedAmount = feeSubmissionService.getTodayFeeCollection(school.getId(), academicYear.getId());
            model.addAttribute("totalFeeSubmittedToday", totalFeeSubmittedAmount.toString());

            //Fetch pending grievances (due today or overdue, not yet closed) for the dashboard panel
            List<Map<String, Object>> pendingGrievances = grievanceService.getPendingDueTodayOrOverdue(school.getId(), academicYear.getId());
            model.addAttribute("pendingGrievances", pendingGrievances);

            // Exam section: "Super Admin" (ROLE_ADMIN) and "Admin" (ROLE_STAFF) only, so nobody else pays for it.
            if (auth.getAuthorities().stream().map(GrantedAuthority::getAuthority)
                    .anyMatch(a -> a.equals("ROLE_ADMIN") || a.equals("ROLE_STAFF"))) {
                try {
                    examDashboardService.view(school.getId(), academicYear.getId(), LocalDate.now())
                            .ifPresent(view -> model.addAttribute("examBoard", view));
                } catch (RuntimeException e) {
                    // The rest of the dashboard must still open.
                    log.error("Exam section of the dashboard could not be loaded", e);
                }
            }
        }
        return "index";

    }

    private boolean isSuperAdminLoggedIn(){
        try{
            Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
            if(authentication.getAuthorities().stream()
                    .anyMatch(a -> a.getAuthority().equals("ROLE_SUPERADMIN"))){
                return true;
            }
        }catch(Exception e){
            e.printStackTrace();
        }
        return false;
    }

    public boolean isSuperAdmin(){
        try{
            Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
            if(authentication.getAuthorities().stream()
                    .anyMatch(a -> a.getAuthority().equals("ROLE_SUPERADMIN"))){
                return true;
            }
            /*// Get full UserDetails object if needed
            Object principal = authentication.getPrincipal();
            if (principal instanceof UserDetails) {
                UserDetails userDetails = (UserDetails) principal;
                // Access other user details if required
                if(userDetails.getUsername().equalsIgnoreCase("super_admin")){
                    return true;
                }
            }*/
        }catch(Exception e){
            e.printStackTrace();
        }
        return false;
    }

    private Date convertToDate(LocalDate localDate) {
        return Date.from(localDate.atStartOfDay(ZoneId.systemDefault()).toInstant());
    }



}
