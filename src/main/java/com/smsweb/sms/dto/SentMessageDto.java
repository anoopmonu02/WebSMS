package com.smsweb.sms.dto;

import java.util.List;

/** One row of the Sent Messages screen: a notification sent to All or to a Class. */
public record SentMessageDto(Long id,
                             String sentOn,
                             String heading,
                             String content,
                             String sentTo,
                             long studentCount,
                             String sentBy,
                             List<Attachment> attachments) {

    public record Attachment(Long id, String name) {
    }
}
