package com.smsweb.sms.controllers.student;

import com.smsweb.sms.models.Users.PasswordResetToken;
import com.smsweb.sms.models.Users.UserEntity;
import com.smsweb.sms.services.globalaccess.EmailService;
import com.smsweb.sms.services.security.ClientIpResolver;
import com.smsweb.sms.services.security.LoginThrottleService;
import com.smsweb.sms.services.users.PasswordResetAttemptService;
import com.smsweb.sms.services.users.PasswordResetTokenService;
import com.smsweb.sms.services.users.UserService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;
import jakarta.servlet.http.HttpServletRequest;

import java.util.Optional;

@Controller
@RequestMapping("/auth")
public class AuthController {

    private static final Logger log = LoggerFactory.getLogger(AuthController.class);

    @Autowired
    private UserService userService;

    @Autowired
    private PasswordResetTokenService passwordResetTokenService;

    @Autowired
    private PasswordResetAttemptService passwordResetAttemptService;

    @Autowired
    private EmailService emailService;

    @Autowired
    private LoginThrottleService loginThrottleService;

    @Autowired
    private ClientIpResolver clientIpResolver;

    @Autowired
    private PasswordEncoder passwordEncoder;

    private static final int MIN_RESET_PASSWORD_LENGTH = 8;

    // Public address of this installation, e.g. https://school.example.com/sms. Used for links sent by e-mail.
    @Value("${app.public-url:}")
    private String publicUrl;

    @GetMapping("/forgot-password")
    public String showForgotPasswordPage() {
        log.info("Inside showForgotPasswordPage");
        return "forgot-password";  // This should be the name of your template
    }

    // Always the same wording whether the email is registered or not, and
    // whether sending actually succeeded — telling the caller which case
    // occurred would let this form be used to enumerate valid accounts.
    private static final String GENERIC_FORGOT_PASSWORD_MESSAGE =
            "If an account exists for that email address, a password reset link has been sent.";

    @PostMapping("/forgot-password")
    public String forgotPassword(@RequestParam("email") String email, Model model, HttpServletRequest request) {
        log.info("Inside forgotPassword");

        if (email == null || email.isBlank()) {
            model.addAttribute("error", "Please enter your email address.");
            return "forgot-password";
        }

        // Per-address limit (one address cannot spam reset mails to many different people). Log mode: never blocks.
        String ip = clientIpResolver.resolve(request);
        if (loginThrottleService.shouldBlockForgotPassword(ip)) {
            model.addAttribute("error", "Too many requests. Please try again later.");
            return "forgot-password";
        }
        loginThrottleService.recordForgotPassword(ip);

        // Throttle — previously unlimited reset requests were possible for the
        // same email with no slowdown (mailbox-spam risk).
        if (passwordResetAttemptService.isLocked(email)) {
            model.addAttribute("error", "Too many requests for this email. Please try again later.");
            return "forgot-password";
        }
        passwordResetAttemptService.recordAttempt(email);

        UserEntity user = userService.findByEmail(email);
        if (user == null) {
            log.info("forgotPassword: no account for submitted email — returning generic response");
            model.addAttribute("message", GENERIC_FORGOT_PASSWORD_MESSAGE);
            return "forgot-password";
        }

        // Check if a token already exists for this user and delete it if necessary
        PasswordResetToken existingToken = passwordResetTokenService.findByUser(user);
        if (existingToken != null) {
            passwordResetTokenService.delete(existingToken);
        }

        // Create a new token for the user
        PasswordResetToken newToken = passwordResetTokenService.createToken(user);
        String baseUrl = resetLinkBaseUrl(request);
        String resetLink = baseUrl + "/auth/reset-password?token=" + newToken.getToken();
        try {
            emailService.sendPasswordResetEmail(user.getEmail(), resetLink);
        } catch (Exception e) {
            // Token was created — delete it so a legitimate retry starts clean.
            passwordResetTokenService.delete(newToken);
            log.error("Password reset email failed for {}: {}", email, e.getMessage(), e);
        }
        model.addAttribute("message", GENERIC_FORGOT_PASSWORD_MESSAGE);
        return "forgot-password";
    }

    @GetMapping("/reset-password")
    public String showResetPasswordPage(@RequestParam("token") String token, Model model) {
        log.info("Inside showResetPasswordPage");
        PasswordResetToken resetToken = passwordResetTokenService.findByToken(token).orElse(null);
        if (resetToken == null || resetToken.isExpired()) {
            model.addAttribute("error", "Invalid or expired password reset token.");
            return "forgot-password";
        }

        model.addAttribute("token", token);
        return "reset-password";  // This should be the name of your template
    }

    // AuthController.java

    @PostMapping("/reset-password")
    public String resetPassword(@RequestParam("token") String token,
                                @RequestParam("password") String password,
                                Model model) {
        log.info("Inside resetPassword");
        Optional<PasswordResetToken> resetTokenOptional = passwordResetTokenService.findByToken(token);

        if (!resetTokenOptional.isPresent()) {
            model.addAttribute("error", "Invalid password reset token.");
            return "forgot-password"; // Redirect or show the error page
        }

        PasswordResetToken resetToken = resetTokenOptional.get();

        if (!passwordResetTokenService.isTokenValid(resetToken)) {
            model.addAttribute("error", "Invalid or expired password reset token.");
            return "forgot-password"; // Redirect or show the error page
        }

        // Checked here because the browser check can be bypassed. The token stays valid so the user can retry.
        if (password.isBlank() || password.length() < MIN_RESET_PASSWORD_LENGTH) {
            model.addAttribute("error", "Password must be at least " + MIN_RESET_PASSWORD_LENGTH + " characters.");
            model.addAttribute("token", token);
            return "reset-password";
        }

        UserEntity user = resetToken.getUser();
        userService.updatePassword(user, password);
        try {
            loginThrottleService.clear(LoginThrottleService.Channel.WEB, user.getUsername()); // the owner proved the email
        } catch (RuntimeException e) {
            log.warn("Password was reset but the sign-in lock could not be cleared: {}", e.getMessage());
        }

        // Invalidate the token after successful password reset
        passwordResetTokenService.invalidateToken(resetToken);

        model.addAttribute("message", "Password has been reset successfully.");
        return "successResetPassword"; // Adjust as needed for your success page
    }

    // The request's host name is chosen by the caller, so it is only a fallback for installations
    // that have not set app.public-url yet.
    private String resetLinkBaseUrl(HttpServletRequest request) {
        if (publicUrl != null && !publicUrl.isBlank()) {
            return publicUrl.trim().replaceAll("/+$", "");
        }
        log.warn("app.public-url (APP_PUBLIC_URL) is not set; building the password reset link from the request address");
        int port = request.getServerPort();
        return request.getScheme() + "://" + request.getServerName()
                + (port == 80 || port == 443 ? "" : ":" + port)
                + request.getContextPath();
    }

    // ── Change Password (for logged-in users) ─────────────────────────────────

    @GetMapping("/change-password")
    public String showChangePasswordPage() {
        log.info("Inside showChangePasswordPage");
        return "change-password";
    }

    @PostMapping("/change-password")
    public String changePassword(
            @RequestParam("currentPassword") String currentPassword,
            @RequestParam("newPassword") String newPassword,
            @RequestParam("confirmPassword") String confirmPassword,
            Model model) {
        log.info("Inside changePassword");

        UserEntity user = userService.getLoggedInUser();
        if (user == null) {
            return "redirect:/login";
        }

        // Validate current password
        if (!passwordEncoder.matches(currentPassword, user.getPassword())) {
            model.addAttribute("error", "Current password is incorrect.");
            return "change-password";
        }

        // Validate new and confirm passwords match
        if (!newPassword.equals(confirmPassword)) {
            model.addAttribute("error", "New password and confirm password do not match.");
            return "change-password";
        }

        // Validate minimum length
        if (newPassword.length() < 6) {
            model.addAttribute("error", "New password must be at least 6 characters.");
            return "change-password";
        }

        userService.updatePassword(user, newPassword);
        model.addAttribute("success", "Password changed successfully.");
        return "change-password";
    }

}
