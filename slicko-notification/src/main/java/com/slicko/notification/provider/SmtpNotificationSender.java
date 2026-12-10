package com.slicko.notification.provider;

import com.slicko.notification.config.MailProperties;
import com.slicko.notification.service.NotificationSender;
import jakarta.mail.MessagingException;
import jakarta.mail.internet.MimeMessage;
import java.util.Properties;
import java.util.regex.Pattern;
import org.springframework.mail.MailAuthenticationException;
import org.springframework.mail.MailParseException;
import org.springframework.mail.MailPreparationException;
import org.springframework.mail.javamail.JavaMailSenderImpl;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.stereotype.Component;

/** Default SMTP adapter of the NotificationSender port; swappable. One attempt per invocation, 10 s timeout. */
@Component
public class SmtpNotificationSender implements NotificationSender {
    private static final Pattern PERMANENT = Pattern.compile(
            "(?i)invalid addresses|user unknown|no such user|mailbox unavailable|address rejected|\\b55[0-4]\\b");

    private final MailProperties props;
    private final JavaMailSenderImpl mailSender;

    public SmtpNotificationSender(MailProperties props) {
        this.props = props;
        this.mailSender = new JavaMailSenderImpl();
        mailSender.setHost(props.getHost());
        mailSender.setPort(props.getPort());
        mailSender.setDefaultEncoding("UTF-8");
        boolean auth = props.getUsername() != null && !props.getUsername().isBlank();
        if (auth) {
            mailSender.setUsername(props.getUsername());
            mailSender.setPassword(props.getPassword());
        }
        Properties p = mailSender.getJavaMailProperties();
        p.put("mail.smtp.auth", String.valueOf(auth));
        p.put("mail.smtp.starttls.enable", String.valueOf(props.isStartTls()));
        p.put("mail.smtp.connectiontimeout", String.valueOf(props.getTimeoutMs()));
        p.put("mail.smtp.timeout", String.valueOf(props.getTimeoutMs()));
        p.put("mail.smtp.writetimeout", String.valueOf(props.getTimeoutMs()));
    }

    @Override public String providerName() { return "SMTP"; }

    @Override
    public SendResult send(OutgoingEmail email) {
        try {
            MimeMessage message = mailSender.createMimeMessage();
            MimeMessageHelper helper = new MimeMessageHelper(message, "UTF-8");
            helper.setFrom(props.getFrom());
            helper.setTo(email.to());
            helper.setSubject(email.subject());
            helper.setText(email.htmlBody(), true);
            mailSender.send(message);
            return SendResult.ok(message.getMessageID());
        } catch (MailParseException | MailPreparationException | MessagingException e) {
            return SendResult.permanentError("INVALID_MESSAGE", brief(e));
        } catch (MailAuthenticationException e) {
            return SendResult.transientError("PROVIDER_AUTH", brief(e));
        } catch (RuntimeException e) {                                   // MailSendException, timeouts, connection errors
            String all = chain(e);
            return PERMANENT.matcher(all).find()
                    ? SendResult.permanentError("PROVIDER_REJECTED", brief(e))
                    : SendResult.transientError("PROVIDER_UNAVAILABLE", brief(e));
        }
    }

    private static String chain(Throwable t) {
        StringBuilder sb = new StringBuilder();
        for (Throwable c = t; c != null && sb.length() < 2000; c = c.getCause()) sb.append(c.getMessage()).append(' ');
        return sb.toString();
    }

    private static String brief(Throwable t) {
        String m = t.getMessage() == null ? t.getClass().getSimpleName() : t.getMessage();
        return m.length() > 500 ? m.substring(0, 500) : m;
    }
}
