package com.slicko.notification.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.slicko.notification.entity.NotificationTemplate;
import com.slicko.notification.exception.TemplateRenderException;
import java.util.Map;
import org.junit.jupiter.api.Test;

class TemplateRendererTest {
    private final TemplateRenderer renderer = new TemplateRenderer();

    private NotificationTemplate template(String subject, String body) {
        NotificationTemplate t = new NotificationTemplate();
        t.setEventType("ORDER_CONFIRMED");
        t.setSubjectTemplate(subject);
        t.setBodyTemplate(body);
        return t;
    }

    @Test void rendersPlaceholdersAndEscapesHtmlInBody() {
        var r = renderer.render(template("Order {{orderNumber}} confirmed", "<p>Order {{orderNumber}}</p>"),
                Map.of("orderNumber", "ORD-<b>1</b>"));
        assertThat(r.subject()).isEqualTo("Order ORD-<b>1</b> confirmed");          // subject is plain text
        assertThat(r.body()).isEqualTo("<p>Order ORD-&lt;b&gt;1&lt;/b&gt;</p>");     // body values are HTML-escaped
    }

    @Test void subjectCannotCarryLineBreaks() {
        var r = renderer.render(template("Hi {{orderNumber}}", "x"), Map.of("orderNumber", "A\r\nBcc: evil@x.com"));
        assertThat(r.subject()).doesNotContain("\r").doesNotContain("\n");
    }

    @Test void missingVariableFailsAndNamesTheVariable() {
        assertThatThrownBy(() -> renderer.render(template("s", "Hi {{confirmedAt}}"), Map.of()))
                .isInstanceOf(TemplateRenderException.class)
                .satisfies(e -> assertThat(((TemplateRenderException) e).variable()).isEqualTo("confirmedAt"));
    }

    @Test void unknownPlaceholderFails() {
        assertThatThrownBy(() -> renderer.render(template("s", "Card {{creditCard}}"), Map.of("creditCard", "1")))
                .isInstanceOf(TemplateRenderException.class).hasMessageContaining("creditCard");
    }

    @Test void expressionsAreNeverEvaluated() {
        assertThatThrownBy(() -> renderer.render(template("s", "{{ 7*7 }}"), Map.of()))
                .isInstanceOf(TemplateRenderException.class);
    }
}
