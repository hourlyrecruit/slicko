package com.slicko.auth.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.stereotype.Service;

@Service
public class EmailService {
    private static final Logger log = LoggerFactory.getLogger(EmailService.class);

    private final ObjectProvider<JavaMailSender> mailSenderProvider;
    private final String from;
    private final String frontendUrl;

    public EmailService(ObjectProvider<JavaMailSender> mailSenderProvider,
                        @Value("${MAIL_FROM:${SES_FROM_ADDRESS:}}") String from,
                        @Value("${FRONTEND_URL:http://localhost:3000}") String frontendUrl) {
        this.mailSenderProvider = mailSenderProvider;
        this.from = from;
        this.frontendUrl = frontendUrl;
    }

    public void sendPasswordReset(String to, String token) {
        String link = frontendUrl + "/reset-password?token=" + token;
        String subject = "Reset your SLICKO password";
        String body = "You requested a password reset.\n\n"
                + "Use this link to set a new password:\n" + link + "\n\n"
                + "This link expires in 30 minutes. If you did not request this, ignore this email.";
        send(to, subject, body);
    }

    public void sendEmailVerification(String to, String token) {
        String link = frontendUrl + "/verify-email?token=" + token;
        String subject = "Verify your SLICKO email";
        String body = "Verify your email address using this link:\n" + link + "\n\n"
                + "This link expires in 24 hours.";
        send(to, subject, body);
    }

    private void send(String to, String subject, String body) {
        JavaMailSender sender = mailSenderProvider.getIfAvailable();
        if (sender == null || from == null || from.isBlank()) {
            log.info("Mail not configured; would send email to {} (subject: {})", to, subject);
            return;
        }
        try {
            SimpleMailMessage msg = new SimpleMailMessage();
            msg.setFrom(from);
            msg.setTo(to);
            msg.setSubject(subject);
            msg.setText(body);
            sender.send(msg);
        } catch (Exception e) {
            log.warn("Failed to send email to {} (subject: {}): {}", to, subject, e.getMessage());
        }
    }
}
