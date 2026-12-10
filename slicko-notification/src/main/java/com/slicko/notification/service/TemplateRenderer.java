package com.slicko.notification.service;

import com.slicko.notification.entity.NotificationTemplate;
import com.slicko.notification.exception.TemplateRenderException;
import com.slicko.notification.util.EventPlaceholders;
import com.slicko.notification.util.HtmlEscaper;
import com.slicko.notification.util.PlaceholderParser;
import java.util.Map;
import java.util.regex.Matcher;
import org.springframework.stereotype.Component;

/**
 * Renders subject and body from event data (F-NOT-02). Values are HTML-escaped in the body; the subject is plain text, so
 * its values only have control characters removed (header-injection safe). Never evaluates expressions.
 */
@Component
public class TemplateRenderer {
    public record Rendered(String subject, String body) {}

    public Rendered render(NotificationTemplate template, Map<String, String> variables) {
        String subject = substitute(template.getSubjectTemplate(), template.getEventType(), variables, false);
        String body = substitute(template.getBodyTemplate(), template.getEventType(), variables, true);
        if (subject.length() > 200) subject = subject.substring(0, 200);
        return new Rendered(subject, body);
    }

    String substitute(String template, String eventType, Map<String, String> vars, boolean escapeHtml) {
        if (PlaceholderParser.hasMalformedToken(template)) {
            throw new TemplateRenderException("Template contains an invalid placeholder expression", null);
        }
        Matcher m = PlaceholderParser.TOKEN.matcher(template);
        StringBuilder out = new StringBuilder();
        while (m.find()) {
            String name = m.group(1);
            if (!EventPlaceholders.isAllowed(eventType, name)) {
                throw new TemplateRenderException("Unknown placeholder: " + name, name);
            }
            String value = vars.get(name);
            if (value == null) {
                throw new TemplateRenderException("Missing required variable: " + name, name);
            }
            String safe = escapeHtml ? HtmlEscaper.escape(value) : value.replaceAll("[\\r\\n\\u0000-\\u001f]", " ");
            m.appendReplacement(out, Matcher.quoteReplacement(safe));
        }
        m.appendTail(out);
        return out.toString();
    }
}
