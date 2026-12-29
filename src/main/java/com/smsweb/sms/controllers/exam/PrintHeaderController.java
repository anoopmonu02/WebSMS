package com.smsweb.sms.controllers.exam;

import com.smsweb.sms.models.permission.AccessType;
import com.smsweb.sms.services.permission.PermissionService;
import com.smsweb.sms.models.admin.School;
import com.smsweb.sms.services.exam.PrintHeaderForm;
import com.smsweb.sms.services.exam.PrintHeaderService;
import jakarta.servlet.http.HttpSession;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.Resource;
import org.springframework.http.*;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * School Profile (report header). Saving is part of App Config (Admin / Super Admin); the logo can also be read
 * by staff, who print the reports. Both use the school of the login session only.
 */
@Controller
public class PrintHeaderController {

    private static final Logger log = LoggerFactory.getLogger(PrintHeaderController.class);

    private final PrintHeaderService service;

    private final PermissionService permissions;

    public PrintHeaderController(PrintHeaderService service, PermissionService permissions) {
        this.service = service;
        this.permissions = permissions;
    }

    @PostMapping("/admin/app-config/general/school-profile")
    @PreAuthorize("hasAnyRole('ROLE_ADMIN','ROLE_SUPERADMIN')")
    @ResponseBody
    public ResponseEntity<Map<String, Object>> save(@ModelAttribute PrintHeaderForm form,
                                                    @RequestParam(value = "logo", required = false) MultipartFile logo,
                                                    @RequestParam(value = "stamp", required = false) MultipartFile stamp,
                                                    HttpSession session) {
        Map<String, Object> result = new LinkedHashMap<>();
        School school = (School) session.getAttribute("school");
        if (school == null) {
            result.put("error", "No school is linked to your login, so this setting can't be saved.");
            return ResponseEntity.badRequest().body(result);
        }
        try {
            service.save(school.getId(), form, logo, stamp);
        } catch (IllegalArgumentException e) {
            result.put("error", e.getMessage());
            return ResponseEntity.badRequest().body(result);
        } catch (Exception e) {
            log.error("Failed to save the school profile", e);
            result.put("error", "Could not save — please try again.");
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(result);
        }
        result.put("message", "Saved. Reports of this branch will use this header.");
        result.put("english", service.view(school.getId(), false));
        result.put("local", service.view(school.getId(), true));
        result.put("ownLogo", service.hasOwnLogo(school.getId()));
        result.put("hasStamp", service.stamp(school.getId()).isPresent());
        return ResponseEntity.ok(result);
    }

    /** A stamp can be misused, so only those who print report cards can read it. */
    @GetMapping("/exam/print-stamp")
    @ResponseBody
    public ResponseEntity<Resource> stamp(HttpSession session) {
        /* Checked here and not with @CheckAccess, whose redirect does not fit a picture response. */
        if (!permissions.hasAccess("EXAM_REPORT_CARD", AccessType.VIEW)) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN).build();
        }
        School school = (School) session.getAttribute("school");
        Path file = school == null ? null : service.stamp(school.getId()).orElse(null);
        if (file == null) {
            return ResponseEntity.notFound().build();
        }
        return ResponseEntity.ok().contentType(MediaType.IMAGE_PNG).cacheControl(CacheControl.noStore())
                .body(new FileSystemResource(file));
    }

    @GetMapping("/exam/print-logo")
    @ResponseBody
    public ResponseEntity<Resource> logo(HttpSession session) throws IOException {
        School school = (School) session.getAttribute("school");
        Path file = school == null ? null : service.logo(school.getId()).orElse(null);
        if (file == null) {
            return ResponseEntity.notFound().build();
        }
        String type = Files.probeContentType(file);
        return ResponseEntity.ok()
                .contentType(type != null && type.startsWith("image/") ? MediaType.parseMediaType(type)
                        : MediaType.APPLICATION_OCTET_STREAM)
                .cacheControl(CacheControl.noStore())
                .body(new FileSystemResource(file));
    }
}
