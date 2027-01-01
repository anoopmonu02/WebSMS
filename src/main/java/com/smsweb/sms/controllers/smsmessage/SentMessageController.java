package com.smsweb.sms.controllers.smsmessage;

import com.smsweb.sms.config.permission.CheckAccess;
import com.smsweb.sms.controllers.BaseController;
import com.smsweb.sms.models.admin.School;
import com.smsweb.sms.models.permission.AccessType;
import com.smsweb.sms.services.smsmessage.SentMessageService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;

/** Sent Messages screen: admins can see and delete notifications sent to All or to a Class. */
@Controller
@RequestMapping("/message/sent")
@PreAuthorize("hasAnyRole('ROLE_ADMIN','ROLE_SUPERADMIN')")
public class SentMessageController extends BaseController {

    private static final Logger log = LoggerFactory.getLogger(SentMessageController.class);

    private final SentMessageService sentMessageService;

    public SentMessageController(SentMessageService sentMessageService) {
        this.sentMessageService = sentMessageService;
    }

    public record DeleteRequest(List<Long> ids) {
    }

    @CheckAccess(screen = "MESSAGE_SEND", type = AccessType.VIEW)
    @GetMapping
    public String page(Model model) {
        model.addAttribute("page", "datatable");
        return "message/sentMessages";
    }

    @CheckAccess(screen = "MESSAGE_SEND", type = AccessType.VIEW)
    @GetMapping("/list")
    @ResponseBody
    public ResponseEntity<?> list(@RequestParam @DateTimeFormat(pattern = "dd/MMM/yyyy") LocalDate from,
                                  @RequestParam @DateTimeFormat(pattern = "dd/MMM/yyyy") LocalDate to,
                                  Model model) {
        School school = (School) model.getAttribute("school");
        if (school == null) {
            return error(HttpStatus.BAD_REQUEST, "No school selected.");
        }
        try {
            return ResponseEntity.ok(sentMessageService.list(school.getId(), from, to));
        } catch (IllegalArgumentException e) {
            return error(HttpStatus.BAD_REQUEST, e.getMessage());
        }
    }

    @CheckAccess(screen = "MESSAGE_SEND", type = AccessType.CREATE)
    @PostMapping("/delete")
    @ResponseBody
    public ResponseEntity<?> delete(@RequestBody DeleteRequest request, Model model, Authentication authentication) {
        School school = (School) model.getAttribute("school");
        if (school == null) {
            return error(HttpStatus.BAD_REQUEST, "No school selected.");
        }
        try {
            int deleted = sentMessageService.delete(school.getId(), request.ids(), authentication.getName());
            return ResponseEntity.ok(Map.of("deleted", deleted));
        } catch (IllegalArgumentException e) {
            return error(HttpStatus.BAD_REQUEST, e.getMessage());
        } catch (Exception e) {
            log.error("Deleting sent messages failed", e);
            return error(HttpStatus.INTERNAL_SERVER_ERROR, "Could not delete. Please try again.");
        }
    }

    private static ResponseEntity<Map<String, String>> error(HttpStatus status, String message) {
        return ResponseEntity.status(status).body(Map.of("error", message));
    }
}
