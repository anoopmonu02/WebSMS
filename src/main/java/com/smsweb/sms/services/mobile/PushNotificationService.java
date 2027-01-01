package com.smsweb.sms.services.mobile;

import java.util.concurrent.TimeUnit;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.LinkedHashSet;
import java.util.ArrayList;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionSynchronization;
import jakarta.annotation.PreDestroy;
import com.google.firebase.messaging.SendResponse;
import com.google.firebase.messaging.AndroidConfig;
import com.google.firebase.FirebaseApp;
import com.google.firebase.messaging.*;
import com.smsweb.sms.models.mobile.FcmDeviceToken;
import com.smsweb.sms.models.student.AcademicStudent;
import com.smsweb.sms.models.student.FamilyAccount;
import com.smsweb.sms.repositories.mobile.FcmDeviceTokenRepository;
import com.smsweb.sms.services.student.AcademicStudentService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Sends push notifications via Firebase Cloud Messaging and owns the
 * FcmDeviceToken table (registration / lookup / cleanup of dead tokens).
 *
 * Every public method here no-ops safely if Firebase was never initialized
 * (see FirebaseConfig) — push notifications are a nice-to-have, not
 * something any existing feature depends on, so a missing/misconfigured
 * credential must never break a caller like SmsMessageService.saveSmsMessage.
 */
@Service
public class PushNotificationService {
    private static final Logger log = LoggerFactory.getLogger(PushNotificationService.class);

    private static final int FCM_BATCH_SIZE = 500;   // Firebase's limit per sendEach call
    private static final int TOKEN_QUERY_SIZE = 1000;

    // Own small pool so a large send never uses request or scheduler threads. When the queue is
    // full the caller sends it itself, so nothing is dropped.
    private final ExecutorService sender = new ThreadPoolExecutor(2, 2, 0L, TimeUnit.MILLISECONDS,
            new ArrayBlockingQueue<>(1000), new ThreadPoolExecutor.CallerRunsPolicy());

    private final FcmDeviceTokenRepository tokenRepository;
    private final AcademicStudentService academicStudentService;
    private final FamilyAccountService familyAccountService;

    public PushNotificationService(FcmDeviceTokenRepository tokenRepository,
                                    AcademicStudentService academicStudentService,
                                    FamilyAccountService familyAccountService) {
        this.tokenRepository = tokenRepository;
        this.academicStudentService = academicStudentService;
        this.familyAccountService = familyAccountService;
    }

    private boolean isEnabled() {
        return !FirebaseApp.getApps().isEmpty();
    }

    // ── Device registration (called from the mobile app after login) ────────

    /**
     * Every student this device's push token should be registered against —
     * the given student plus every other student sharing the same parent
     * mobile. Mirrors MobileAuthController's Switch Student lookup exactly
     * (SiblingGroup first, FamilyAccount-by-mobile1 fallback), so a device
     * always receives pushes for precisely the set of children the app's
     * switcher shows — including a guardian's case where one mobile number
     * covers wards who aren't blood siblings (e.g. a nephew/niece).
     */
    private List<AcademicStudent> resolveFamily(AcademicStudent student) {
        String mobile = student.getStudent().getMobile1();
        if (mobile == null || mobile.isBlank()) {
            FamilyAccount fa = student.getStudent().getFamilyAccount();
            if (fa != null) mobile = fa.getMobile();
        }
        if (mobile == null || mobile.isBlank()) return List.of(student);

        List<AcademicStudent> family = academicStudentService.findSiblingsByMobile(mobile);
        if (family.isEmpty()) {
            FamilyAccount fa = familyAccountService.findActive(mobile).orElse(null);
            family = fa != null ? academicStudentService.findActiveByFamilyAccount(fa) : List.of();
        }
        return family.isEmpty() ? List.of(student) : family;
    }

    /**
     * Registers this device's push token against every student in the
     * signed-in parent's family, not just the one currently active in the
     * app. One token now maps to N rows (one per family student — see
     * FcmDeviceToken's composite unique index on token+academicStudent), so
     * a push targeted at a sibling the parent isn't currently viewing still
     * reaches this device instead of finding zero registered tokens.
     *
     * Also sweeps away any existing row for this same token that points at
     * a student OUTSIDE the current family — guards against a token that
     * previously belonged to a different family's device (e.g. a shared or
     * resold phone) permanently leaking pushes to the wrong household.
     */
    public void registerDevice(AcademicStudent academicStudent, String token) {
        if (token == null || token.isBlank()) return;
        LocalDateTime now = LocalDateTime.now();
        List<AcademicStudent> family = resolveFamily(academicStudent);

        for (AcademicStudent member : family) {
            FcmDeviceToken row = tokenRepository
                    .findByTokenAndAcademicStudent_Id(token, member.getId())
                    .orElse(null);
            if (row == null) {
                tokenRepository.save(new FcmDeviceToken(member, token, now, now));
            } else {
                row.setUpdatedAt(now);
                tokenRepository.save(row);
            }
        }

        Set<Long> familyIds = family.stream().map(AcademicStudent::getId).collect(Collectors.toSet());
        for (FcmDeviceToken existing : tokenRepository.findAllByToken(token)) {
            if (!familyIds.contains(existing.getAcademicStudent().getId())) {
                log.info("Removing out-of-family FCM token row: token=...{} studentId={}",
                        tail(token), existing.getAcademicStudent().getId());
                tokenRepository.delete(existing);
            }
        }

        log.info("Device registered: token=...{} familyStudentIds={}", tail(token), familyIds);
    }

    /**
     * Unregisters a device token from the WHOLE family — but only if it
     * currently belongs to the calling student, so any authenticated mobile
     * user can't unregister an arbitrary token (e.g. a leaked/observed one)
     * and silently kill another family's push notifications. Deletes every
     * row for this token, not just the calling student's, since logging out
     * on a shared device should stop pushes for every sibling on it too.
     */
    public void unregisterDevice(String token, Long academicStudentId) {
        if (token == null || token.isBlank()) return;
        boolean owns = tokenRepository.existsByTokenAndAcademicStudent_Id(token, academicStudentId);
        if (!owns) {
            log.warn("unregisterDevice: token does not belong to academicStudentId={} — ignored", academicStudentId);
            return;
        }
        tokenRepository.deleteByToken(token);
    }

    // ── Sending ───────────────────────────────────────────────────────────

    // Data-payload "type" values — the Flutter app reads this to decide which
    // tab to jump to on tap (see push_notification_service.dart /
    // MainShell._onIssuesPush and friends). Keep these two lists in sync.
    public static final String TYPE_COMPLAINT     = "complaint";     // → Issues tab
    public static final String TYPE_NOTIFICATION  = "notification";  // → Home/Notices tab
    public static final String TYPE_FEE           = "fee";           // → Fees tab
    public static final String TYPE_RESULT        = "result";        // → Results tab (feature: result-declared push)

    /**
     * Sends the same title/body to every device registered for each of the
     * given students, tagged with [type] so the app knows which tab to open
     * on tap. Called from several places (complaints, general notices,
     * absent-student notices, birthday notices, fee reminders, fee
     * submission confirmations, exam-result declarations).
     *
     * Returns immediately: the push goes out on a background thread, so a
     * save never waits for Firebase. If the caller is inside a transaction,
     * it is sent only after that transaction commits. Failures are logged and
     * never reach the caller. A push still queued when the server stops is
     * lost; the message itself is already saved and visible in the app.
     *
     * Every push's data payload carries the recipient's academicStudentId, so
     * the app can switch to the right child before deep-linking.
     */
    public void sendToStudents(List<AcademicStudent> students, String title, String body, String type) {
        try {
            if (!isEnabled()) {
                log.debug("Push notifications disabled (Firebase not configured) — skipping send.");
                return;
            }
            if (students == null || students.isEmpty()) return;

            // Only ids cross to the sender thread: entities must not be lazy-loaded there
            List<Long> studentIds = students.stream().map(AcademicStudent::getId).distinct().toList();
            Runnable send = () -> sender.execute(() -> deliver(studentIds, title, body, type));

            if (TransactionSynchronizationManager.isSynchronizationActive()) {
                TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                    @Override
                    public void afterCommit() {
                        send.run();
                    }
                });
            } else {
                send.run();
            }
        } catch (Exception e) {
            log.warn("sendToStudents failed — push notification skipped, caller unaffected", e);
        }
    }

    /** Runs on a sender thread: one token query per chunk of students, then Firebase batches. */
    private void deliver(List<Long> studentIds, String title, String body, String type) {
        try {
            log.info("Push send starting: type={} title={} recipientStudents={}", type, title, studentIds.size());

            List<String> tokens = new ArrayList<>();
            List<Message> messages = new ArrayList<>();
            for (int i = 0; i < studentIds.size(); i += TOKEN_QUERY_SIZE) {
                List<Long> chunk = studentIds.subList(i, Math.min(i + TOKEN_QUERY_SIZE, studentIds.size()));
                // Only the two values needed: no student entities are loaded
                for (Object[] row : tokenRepository.findTokensByAcademicStudentIds(chunk)) {
                    String token = (String) row[0];
                    tokens.add(token);
                    messages.add(toMessage(token, title, body, type, (Long) row[1]));
                }
            }

            int sent = 0;
            int failed = 0;
            Set<String> deadTokens = new LinkedHashSet<>();
            for (int i = 0; i < messages.size(); i += FCM_BATCH_SIZE) {
                int end = Math.min(i + FCM_BATCH_SIZE, messages.size());
                try {
                    List<SendResponse> responses =
                            FirebaseMessaging.getInstance().sendEach(messages.subList(i, end)).getResponses();
                    for (int k = 0; k < responses.size(); k++) {
                        SendResponse response = responses.get(k);
                        if (response.isSuccessful()) {
                            sent++;
                            continue;
                        }
                        failed++;
                        MessagingErrorCode code = response.getException().getMessagingErrorCode();
                        if (code == MessagingErrorCode.UNREGISTERED || code == MessagingErrorCode.INVALID_ARGUMENT) {
                            // App was uninstalled, or the token is otherwise dead
                            deadTokens.add(tokens.get(i + k));
                        } else {
                            log.warn("Push send failed: type={} errorCode={} token=...{}",
                                    type, code, tail(tokens.get(i + k)), response.getException());
                        }
                    }
                } catch (FirebaseMessagingException e) {
                    failed += end - i;
                    log.warn("Push batch failed: type={} size={}", type, end - i, e);
                }
            }

            if (!deadTokens.isEmpty()) {
                tokenRepository.deleteAllByTokenIn(new ArrayList<>(deadTokens));
            }
            log.info("Push send finished: type={} recipientStudents={} tokensAttempted={} sent={} failed={} deadTokensRemoved={}",
                    type, studentIds.size(), messages.size(), sent, failed, deadTokens.size());
        } catch (Exception e) {
            log.warn("Push delivery failed: type={} title={}", type, title, e);
        }
    }

    private static Message toMessage(String token, String title, String body, String type, Long academicStudentId) {
        Message.Builder builder = Message.builder()
                .setToken(token)
                .setNotification(Notification.builder().setTitle(title).setBody(body).build())
                // Ask Android to deliver at once even when the phone is idle
                .setAndroidConfig(AndroidConfig.builder().setPriority(AndroidConfig.Priority.HIGH).build())
                .putData("type", type != null ? type : TYPE_COMPLAINT);
        if (academicStudentId != null) {
            builder.putData("academicStudentId", String.valueOf(academicStudentId));
        }
        return builder.build();
    }

    @PreDestroy
    void shutdown() {
        sender.shutdown();
        try {
            if (!sender.awaitTermination(20, TimeUnit.SECONDS)) {
                log.warn("Push sender stopped with notifications still queued");
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    /** Back-compat overload — defaults to the original "complaint" tagging. */
    public void sendToStudents(List<AcademicStudent> students, String title, String body) {
        sendToStudents(students, title, body, TYPE_COMPLAINT);
    }

    /** Last 8 chars of a token, for log correlation without dumping the full value repeatedly. */
    private static String tail(String token) {
        if (token == null) return "";
        return token.length() <= 8 ? token : token.substring(token.length() - 8);
    }
}
