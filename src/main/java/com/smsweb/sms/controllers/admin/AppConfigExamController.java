package com.smsweb.sms.controllers.admin;

import com.smsweb.sms.models.admin.School;
import com.smsweb.sms.services.exam.ExamSettings;
import com.smsweb.sms.services.exam.ExamSettingsService;
import jakarta.servlet.http.HttpSession;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

/** App Config > Examination tab. Admin and Super Admin only; the school comes from the login session. */
@RestController
@RequestMapping("/admin/app-config/examination")
@PreAuthorize("hasAnyRole('ROLE_ADMIN','ROLE_SUPERADMIN')")
public class AppConfigExamController {

    private static final Logger log = LoggerFactory.getLogger(AppConfigExamController.class);

    private final ExamSettingsService service;

    public AppConfigExamController(ExamSettingsService service) {
        this.service = service;
    }

    @PostMapping
    public ResponseEntity<Map<String, Object>> save(@ModelAttribute ExamSettings settings, HttpSession session) {
        School school = (School) session.getAttribute("school");
        if (school == null) {
            return ResponseEntity.badRequest().body(Map.of("error",
                    "No school is linked to your login, so this setting can't be saved."));
        }
        try {
            service.save(school.getId(), settings);
            return ResponseEntity.ok(Map.of("message", "Examination settings saved for this branch."));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
        } catch (Exception e) {
            log.error("Failed to save the examination settings", e);
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                    .body(Map.of("error", "Could not save — please try again."));
        }
    }
}
