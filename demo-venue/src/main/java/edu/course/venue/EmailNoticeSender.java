package edu.course.venue;

public final class EmailNoticeSender implements NoticeSender {
    @Override
    public void send(String recipient, String message) {
        System.out.printf("模拟邮件发送给 %s：%s%n", recipient, message);
    }
}
