package com.slicko.notification.exception;

/** Render error: unknown placeholder or missing required variable (the message names the variable). Notification -> FAILED. */
public class TemplateRenderException extends RuntimeException {
    private final String variable;
    public TemplateRenderException(String message, String variable) { super(message); this.variable = variable; }
    public String variable() { return variable; }
}
