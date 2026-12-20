package com.campuscore.notification;

import java.time.Instant;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.stereotype.Component;

/**
 * NTF-05: sends email through SMTP when spring.mail.host is configured. Without it (development, tests),
 * messages are logged and kept in a small in-memory outbox the registrar can look at.
 */
@Component
public class MailGateway {
    private static final Logger log = LoggerFactory.getLogger(MailGateway.class);

    public record OutboxMessage(String to, String subject, String body, Instant at, boolean delivered) {}

    private final ObjectProvider<JavaMailSender> sender;
    private final String from;
    private final Deque<OutboxMessage> outbox = new ArrayDeque<>();

    public MailGateway(ObjectProvider<JavaMailSender> sender, @Value("${campuscore.mail.from:no-reply@campuscore.edu}") String from) {
        this.sender = sender;
        this.from = from;
    }

    public void send(String to, String subject, String body) {
        JavaMailSender mail = sender.getIfAvailable();
        boolean delivered = false;
        if (mail != null) {
            try {
                SimpleMailMessage m = new SimpleMailMessage();
                m.setFrom(from);
                m.setTo(to);
                m.setSubject(subject);
                m.setText(body);
                mail.send(m);
                delivered = true;
            } catch (RuntimeException e) {
                log.warn("Email to {} failed: {}", to, e.getMessage());
            }
        } else {
            log.info("Email (no SMTP configured) to {}: {}", to, subject);
        }
        synchronized (outbox) {
            outbox.addFirst(new OutboxMessage(to, subject, body, Instant.now(), delivered));
            while (outbox.size() > 50) outbox.removeLast();
        }
    }

    public List<OutboxMessage> outbox() {
        synchronized (outbox) {
            return List.copyOf(outbox);
        }
    }
}
