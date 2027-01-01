package com.smsweb.sms.services.smsmessage;

import com.smsweb.sms.dto.SentMessageDto;
import com.smsweb.sms.helper.FileHandleHelper;
import com.smsweb.sms.models.messaging.SmsMessage;
import com.smsweb.sms.models.messaging.SmsMessageAttachment;
import com.smsweb.sms.repositories.smsmessage.SmsMessageAttachmentRepository;
import com.smsweb.sms.repositories.smsmessage.SmsMessageReadStatusRepository;
import com.smsweb.sms.repositories.smsmessage.SmsMessageRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.text.SimpleDateFormat;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Lists and permanently deletes notifications sent to All or to a Class.
 * Every call is limited to one school, which the caller takes from the session.
 * Messages sent to a single student, complaints and activities are never listed or deleted here.
 */
@Service
public class SentMessageService {

    private static final Logger log = LoggerFactory.getLogger(SentMessageService.class);
    private static final int MAX_RANGE_DAYS = 366;
    private static final int MAX_DELETE = 200;
    private static final List<String> BULK_TYPES =
            List.of(SmsMessage.RECIPIENT_TYPE_ALL, SmsMessage.RECIPIENT_TYPE_CLASS);

    private final SmsMessageRepository messageRepository;
    private final SmsMessageAttachmentRepository attachmentRepository;
    private final SmsMessageReadStatusRepository readStatusRepository;
    private final FileHandleHelper fileHandleHelper;

    public SentMessageService(SmsMessageRepository messageRepository,
                              SmsMessageAttachmentRepository attachmentRepository,
                              SmsMessageReadStatusRepository readStatusRepository,
                              FileHandleHelper fileHandleHelper) {
        this.messageRepository = messageRepository;
        this.attachmentRepository = attachmentRepository;
        this.readStatusRepository = readStatusRepository;
        this.fileHandleHelper = fileHandleHelper;
    }

    @Transactional(readOnly = true)
    public List<SentMessageDto> list(Long schoolId, LocalDate from, LocalDate to) {
        if (from == null || to == null || from.isAfter(to)) {
            throw new IllegalArgumentException("Please select a valid date range.");
        }
        if (from.plusDays(MAX_RANGE_DAYS).isBefore(to)) {
            throw new IllegalArgumentException("Please select a range of one year or less.");
        }
        List<SmsMessage> messages = messageRepository.findSentBulkNotifications(
                schoolId, BULK_TYPES, startOf(from), startOf(to.plusDays(1)));
        if (messages.isEmpty()) {
            return List.of();
        }
        List<Long> ids = messages.stream().map(SmsMessage::getId).toList();

        // One query each for recipients, text and attachments, however many rows are listed
        Map<Long, Long> counts = new HashMap<>();
        for (Object[] row : messageRepository.countRecipientsByMessageIds(ids)) {
            counts.put(((Number) row[0]).longValue(), ((Number) row[1]).longValue());
        }
        Map<Long, String> contents = new HashMap<>();
        for (Object[] row : messageRepository.findContentsByMessageIds(ids)) {
            contents.putIfAbsent((Long) row[0], (String) row[1]);
        }
        Map<Long, List<SentMessageDto.Attachment>> attachments = new HashMap<>();
        for (SmsMessageAttachment a : attachmentRepository.findAllBySmsMessage_IdInOrderByIdAsc(ids)) {
            attachments.computeIfAbsent(a.getSmsMessage().getId(), k -> new ArrayList<>())
                    .add(new SentMessageDto.Attachment(a.getId(), a.getOriginalFileName()));
        }

        SimpleDateFormat format = new SimpleDateFormat("dd/MMM/yyyy hh:mm a");
        return messages.stream().map(m -> new SentMessageDto(
                m.getId(),
                m.getCreatedAt() == null ? "" : format.format(m.getCreatedAt()),
                m.getSmsHeading(),
                contents.getOrDefault(m.getId(), ""),
                sentTo(m),
                counts.getOrDefault(m.getId(), 0L),
                m.getCreatedBy() == null ? "" : m.getCreatedBy().getUsername(),
                attachments.getOrDefault(m.getId(), List.of())
        )).toList();
    }

    /**
     * Permanently deletes the given messages with their text, recipients, read status and
     * attachments. Ids that are not a bulk notification of this school are ignored.
     *
     * @return number of messages deleted
     */
    @Transactional
    public int delete(Long schoolId, List<Long> ids, String deletedBy) {
        Set<Long> requested = new LinkedHashSet<>();
        if (ids != null) {
            ids.stream().filter(id -> id != null).forEach(requested::add);
        }
        if (requested.isEmpty()) {
            throw new IllegalArgumentException("Please select at least one message.");
        }
        if (requested.size() > MAX_DELETE) {
            throw new IllegalArgumentException("Please delete at most " + MAX_DELETE + " messages at a time.");
        }

        List<SmsMessage> messages = messageRepository.findAllById(requested).stream()
                .filter(m -> m.getSchool().getId().equals(schoolId))
                .filter(m -> SmsMessage.MESSAGE_TYPE_NOTIFICATION.equals(m.getMessageType()))
                .filter(m -> BULK_TYPES.contains(m.getRecipientType()))
                .toList();
        if (messages.isEmpty()) {
            return 0;
        }
        List<Long> messageIds = messages.stream().map(SmsMessage::getId).toList();

        Set<String> storedFiles = new LinkedHashSet<>();
        attachmentRepository.findAllBySmsMessage_IdInOrderByIdAsc(messageIds)
                .forEach(a -> storedFiles.add(a.getStoredFileName()));

        messages.forEach(m -> log.info("Sent message deleted by {}: id={}, schoolId={}, sentTo={}, heading={}",
                deletedBy, m.getId(), schoolId, sentTo(m), m.getSmsHeading()));

        readStatusRepository.deleteByMessageIds(messageIds);
        // Cascades to conversations and attachments; Hibernate removes the recipient rows
        messageRepository.deleteAll(messages);
        messageRepository.flush();

        // A multi-class send shares one file between its messages: keep it while any of them is left
        List<String> unusedFiles = storedFiles.stream()
                .filter(name -> attachmentRepository.countByStoredFileName(name) == 0)
                .toList();
        deleteFilesAfterCommit(unusedFiles);
        return messages.size();
    }

    private static String sentTo(SmsMessage m) {
        if (SmsMessage.RECIPIENT_TYPE_ALL.equals(m.getRecipientType())) {
            return "All students";
        }
        String grade = m.getGrade() == null ? "" : m.getGrade().getGradeName();
        String section = m.getSection() == null ? "" : m.getSection().getSectionName();
        return "Class " + grade + " - " + section;
    }

    private static Date startOf(LocalDate day) {
        return Date.from(day.atStartOfDay(ZoneId.systemDefault()).toInstant());
    }

    /** Files go only once the database delete is committed, so a rollback never loses them. */
    private void deleteFilesAfterCommit(List<String> storedFiles) {
        if (storedFiles.isEmpty()) {
            return;
        }
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                for (String name : storedFiles) {
                    try {
                        File file = fileHandleHelper.resolveMessageAttachmentFile(name);
                        if (file != null) {
                            Files.deleteIfExists(file.toPath());
                        }
                    } catch (IOException e) {
                        log.warn("Could not delete attachment file {}", name, e);
                    }
                }
            }
        });
    }
}
