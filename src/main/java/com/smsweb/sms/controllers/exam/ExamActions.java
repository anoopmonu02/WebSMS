package com.smsweb.sms.controllers.exam;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

/** Runs a save or delete and turns the outcome into a flash message. */
final class ExamActions {
    private static final Logger log = LoggerFactory.getLogger(ExamActions.class);

    private ExamActions() {
    }

    static boolean run(RedirectAttributes ra, String success, String conflict, Runnable action) {
        try {
            action.run();
            if (success != null) {
                ra.addFlashAttribute("success", success);
            }
            return true;
        } catch (IllegalArgumentException e) {
            ra.addFlashAttribute("error", e.getMessage());
        } catch (DataIntegrityViolationException e) {
            log.warn(conflict, e);
            ra.addFlashAttribute("error", conflict);
        } catch (Exception e) {
            log.error("Examination master action failed", e);
            ra.addFlashAttribute("error", "Something went wrong. Please try again.");
        }
        return false;
    }
}
