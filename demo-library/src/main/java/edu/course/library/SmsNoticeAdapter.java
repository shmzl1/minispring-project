package edu.course.library;

import java.util.Objects;

public final class SmsNoticeAdapter implements NoticeSender {
    private final LegacySmsClient smsClient;

    public SmsNoticeAdapter(LegacySmsClient smsClient) {
        this.smsClient = Objects.requireNonNull(smsClient, "Legacy SMS client");
    }

    @Override
    public void send(String recipient, String message) {
        if (!smsClient.pushText(recipient, message)) {
            throw new NoticeDeliveryException("SMS delivery failed for recipient '" + recipient + "'");
        }
    }
}
