package com.slicko.notification.util;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class UtilTest {
    @Test void placeholderParsing() {
        assertThat(PlaceholderParser.placeholders("Hello {{firstName}}, order {{ orderNumber }} {{firstName}}"))
                .containsExactly("firstName", "orderNumber");
        assertThat(PlaceholderParser.hasMalformedToken("Hi {{firstName}}")).isFalse();
        assertThat(PlaceholderParser.hasMalformedToken("Hi {{ 1+1 }}")).isTrue();      // expressions are never evaluated
        assertThat(PlaceholderParser.hasMalformedToken("Hi {{a.b}}")).isTrue();
    }

    @Test void htmlIsEscaped() {
        assertThat(HtmlEscaper.escape("<script>alert('x')</script> & \"q\""))
                .isEqualTo("&lt;script&gt;alert(&#39;x&#39;)&lt;/script&gt; &amp; &quot;q&quot;");
        assertThat(HtmlEscaper.escape(null)).isEmpty();
    }

    @Test void emailValidation() {
        assertThat(EmailValidator.isValid("priya@example.com")).isTrue();
        assertThat(EmailValidator.isValid("a.b+tag@mail.example.co.in")).isTrue();
        assertThat(EmailValidator.isValid(null)).isFalse();
        assertThat(EmailValidator.isValid("")).isFalse();
        assertThat(EmailValidator.isValid("no-at-sign")).isFalse();
        assertThat(EmailValidator.isValid("a@b")).isFalse();
        assertThat(EmailValidator.isValid("a b@example.com")).isFalse();
        assertThat(EmailValidator.isValid("a@example.com\nBcc: x@y.com")).isFalse();
        assertThat(EmailValidator.isValid("x".repeat(65) + "@example.com")).isFalse();
    }

    @Test void emailMasking() {
        assertThat(MaskingUtil.maskEmail("priya@example.com")).isEqualTo("p***@example.com");
        assertThat(MaskingUtil.maskEmail(null)).isEqualTo("***");
    }

    @Test void placeholderContract() {
        assertThat(EventPlaceholders.isAllowed("ORDER_CONFIRMED", "orderNumber")).isTrue();
        assertThat(EventPlaceholders.isAllowed("ORDER_CONFIRMED", "eventId")).isTrue();
        assertThat(EventPlaceholders.isAllowed("ORDER_CONFIRMED", "creditCard")).isFalse();
        assertThat(EventPlaceholders.isAllowed("NO_SUCH_EVENT", "orderId")).isFalse();
    }
}
