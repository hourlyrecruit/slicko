package com.slicko.notification.util;

import java.util.LinkedHashSet;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Parses {{placeholder}} tokens. Only plain names are accepted; no expressions are ever evaluated
 * (notification-service.md F-NOT-02).
 */
public final class PlaceholderParser {
    public static final Pattern TOKEN = Pattern.compile("\\{\\{\\s*([A-Za-z][A-Za-z0-9_]*)\\s*\\}\\}");
    private PlaceholderParser() {}

    /** Names of all well-formed placeholders in the template, in order of first appearance. */
    public static Set<String> placeholders(String template) {
        Set<String> out = new LinkedHashSet<>();
        if (template == null) return out;
        Matcher m = TOKEN.matcher(template);
        while (m.find()) out.add(m.group(1));
        return out;
    }

    /** True when braces remain after removing well-formed placeholders (e.g. "{{ 1+1 }}"). */
    public static boolean hasMalformedToken(String template) {
        if (template == null) return false;
        String rest = TOKEN.matcher(template).replaceAll("");
        return rest.contains("{{") || rest.contains("}}");
    }
}
