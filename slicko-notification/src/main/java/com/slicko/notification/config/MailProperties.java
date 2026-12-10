package com.slicko.notification.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/** SMTP provider settings. Credentials come from configuration (environment), never from the database. */
@Component
@ConfigurationProperties(prefix = "slicko.mail")
public class MailProperties {
    private String host = "localhost";
    private int port = 1025;
    private String username;
    private String password;
    private String from = "no-reply@slicko.local";
    private boolean startTls = false;
    private int timeoutMs = 10_000;     // provider timeout 10 s (Proposed)

    public String getHost() { return host; }
    public void setHost(String v) { this.host = v; }
    public int getPort() { return port; }
    public void setPort(int v) { this.port = v; }
    public String getUsername() { return username; }
    public void setUsername(String v) { this.username = v; }
    public String getPassword() { return password; }
    public void setPassword(String v) { this.password = v; }
    public String getFrom() { return from; }
    public void setFrom(String v) { this.from = v; }
    public boolean isStartTls() { return startTls; }
    public void setStartTls(boolean v) { this.startTls = v; }
    public int getTimeoutMs() { return timeoutMs; }
    public void setTimeoutMs(int v) { this.timeoutMs = v; }
}
