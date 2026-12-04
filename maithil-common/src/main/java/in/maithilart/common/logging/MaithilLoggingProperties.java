package in.maithilart.common.logging;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Dynamic, per-microservice logging and distributed call-flow tracing configuration.
 * Override any property in application.properties / application-local.properties / env vars.
 */
@ConfigurationProperties(prefix = "maithil.logging")
public class MaithilLoggingProperties {

    /** Master toggle for standardized request & method travel logging. */
    private boolean enabled = true;

    /** Log incoming HTTP API entry and exit with status, caller, user, and duration. */
    private boolean traceRequests = true;

    /** Log method-by-method travel across Controller -> Service -> FeignClient (and @Loggable). */
    private boolean traceMethods = true;

    /** Include serialized method inputs (arguments) in trace logs. */
    private boolean logArgs = true;

    /** Include serialized method outputs (return value) in trace logs. */
    private boolean logResult = true;

    /** Also trace Spring Data JPA Repository calls when debugging DB interactions. */
    private boolean logRepositories = false;

    /** Mask sensitive fields (passwords, tokens, secrets, OTP, CVV, etc.) before logging. */
    private boolean maskSensitive = true;

    /** Maximum character length for logged argument/result payloads. */
    private int maxPayloadLength = 400;

    /** Threshold in milliseconds above which requests/methods are highlighted as SLOW (WARN). */
    private long slowThresholdMs = 1000;

    /** Directory where rolling <service>.log and <service>-error.log files are written. */
    private String filePath = "logs";

    /** Keys (case-insensitive substring match) whose values are masked as ***. */
    private List<String> maskKeys = new ArrayList<>(Arrays.asList(
            "password", "pwd", "pass", "secret", "token", "accesstoken", "refreshtoken",
            "authorization", "apikey", "apisecret", "razorpaykeysecret", "cvv", "otp", "pin", "cardnumber"
    ));

    /** Request paths excluded from HTTP API entry/exit tracing. */
    private List<String> excludePaths = new ArrayList<>(Arrays.asList(
            "/actuator/**", "/swagger-ui/**", "/swagger-ui.html", "/v3/api-docs/**",
            "/favicon.ico", "/error", "/static/**", "/assets/**", "/**/*.html", "/**/*.css", "/**/*.js"
    ));

    public boolean isEnabled() {
        return enabled;
    }

    public void setEnabled(boolean enabled) {
        this.enabled = enabled;
    }

    public boolean isTraceRequests() {
        return traceRequests;
    }

    public void setTraceRequests(boolean traceRequests) {
        this.traceRequests = traceRequests;
    }

    public boolean isTraceMethods() {
        return traceMethods;
    }

    public void setTraceMethods(boolean traceMethods) {
        this.traceMethods = traceMethods;
    }

    public boolean isLogArgs() {
        return logArgs;
    }

    public void setLogArgs(boolean logArgs) {
        this.logArgs = logArgs;
    }

    public boolean isLogResult() {
        return logResult;
    }

    public void setLogResult(boolean logResult) {
        this.logResult = logResult;
    }

    public boolean isLogRepositories() {
        return logRepositories;
    }

    public void setLogRepositories(boolean logRepositories) {
        this.logRepositories = logRepositories;
    }

    public boolean isMaskSensitive() {
        return maskSensitive;
    }

    public void setMaskSensitive(boolean maskSensitive) {
        this.maskSensitive = maskSensitive;
    }

    public int getMaxPayloadLength() {
        return maxPayloadLength;
    }

    public void setMaxPayloadLength(int maxPayloadLength) {
        this.maxPayloadLength = maxPayloadLength;
    }

    public long getSlowThresholdMs() {
        return slowThresholdMs;
    }

    public void setSlowThresholdMs(long slowThresholdMs) {
        this.slowThresholdMs = slowThresholdMs;
    }

    public String getFilePath() {
        return filePath;
    }

    public void setFilePath(String filePath) {
        this.filePath = filePath;
    }

    public List<String> getMaskKeys() {
        return maskKeys;
    }

    public void setMaskKeys(List<String> maskKeys) {
        this.maskKeys = maskKeys != null ? maskKeys : new ArrayList<>();
    }

    public List<String> getExcludePaths() {
        return excludePaths;
    }

    public void setExcludePaths(List<String> excludePaths) {
        this.excludePaths = excludePaths != null ? excludePaths : new ArrayList<>();
    }
}
