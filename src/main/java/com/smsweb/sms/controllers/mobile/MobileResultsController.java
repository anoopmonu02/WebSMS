package com.smsweb.sms.controllers.mobile;

import com.smsweb.sms.dto.mobile.ApiResponse;
import com.smsweb.sms.models.student.AcademicStudent;
import com.smsweb.sms.services.mobile.MobileAcademicYearService;
import com.smsweb.sms.services.mobile.MobileExamResultService;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Exam result endpoints for the student mobile app.
 *
 * GET /api/v1/results[?academicStudentId=..]
 * GET /api/v1/results/subjects?examId=..[&academicStudentId=..]
 */
@RestController
@RequestMapping("/api/v1/results")
public class MobileResultsController {
    private static final Logger log = LoggerFactory.getLogger(MobileResultsController.class);

    private final MobileExamResultService examResults;
    private final MobileAcademicYearService academicYearService;  // new, mobile-only

    public MobileResultsController(MobileExamResultService examResults,
                                    MobileAcademicYearService academicYearService) {
        this.examResults = examResults;
        this.academicYearService = academicYearService;
    }

    // ── GET /api/v1/results ───────────────────────────────────────────────────

    @GetMapping
    public ResponseEntity<ApiResponse<List<Map<String, Object>>>> getResults(
            @RequestParam(required = false) Long academicStudentId,
            HttpServletRequest request) {
        log.info("Inside getResults");

        Long jwtAcademicStudentId = (Long) request.getAttribute("academicStudentId");

        Optional<AcademicStudent> target = academicYearService
                .resolveTargetAcademicStudent(academicStudentId, jwtAcademicStudentId);
        if (target.isEmpty()) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN)
                    .body(ApiResponse.error("Requested student record is not accessible"));
        }
        return ResponseEntity.ok(ApiResponse.success(examResults.results(target.get())));
    }

    // ── GET /api/v1/results/subjects?examId=..[&academicStudentId=..] ─────────

    /** Subject-wise marks of one published exam. */
    @GetMapping("/subjects")
    public ResponseEntity<ApiResponse<Map<String, Object>>> getSubjects(
            @RequestParam Long examId,
            @RequestParam(required = false) Long academicStudentId,
            HttpServletRequest request) {
        Long jwtAcademicStudentId = (Long) request.getAttribute("academicStudentId");

        Optional<AcademicStudent> target = academicYearService
                .resolveTargetAcademicStudent(academicStudentId, jwtAcademicStudentId);
        if (target.isEmpty()) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN)
                    .body(ApiResponse.error("Requested student record is not accessible"));
        }
        return examResults.subjects(target.get(), examId)
                .map(data -> ResponseEntity.ok(ApiResponse.success(data)))
                .orElseGet(() -> ResponseEntity.status(HttpStatus.NOT_FOUND)
                        .body(ApiResponse.error("Subject-wise marks are not available for this exam")));
    }
}
