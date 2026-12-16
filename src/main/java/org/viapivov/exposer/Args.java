package org.viapivov.exposer;

import java.util.Properties;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class Args {

    private static final int MIN_PORT = 1;
    private static final int MAX_PORT = 65535;
    private static final String DEFAULT_HOST = "127.0.0.1";

    private static final Pattern PARAM_PATTERN = Pattern
            .compile("(?<klass>[^@:]+)@(?:(?<host>[^@:]+):)?(?<port>\\d+)(?<async>a)?");

    public static final int PARALLELISM;
    public static final int THREAD_PRIORITY;
    public static final boolean IS_DAEMON;
    public static final String DEFAULT_BIND_HOST;

    private static final String THREAD_NAME;

    static {
        Properties properties = System.getProperties();
        PARALLELISM = parsePositiveInt(properties.getProperty("jexposer.parallelism"), 4);
        THREAD_PRIORITY = parsePriority(properties.getProperty("jexposer.thread.priority"), Thread.NORM_PRIORITY);
        THREAD_NAME = properties.getProperty("jexposer.thread.name");
        IS_DAEMON = Boolean.parseBoolean(properties.getProperty("jexposer.thread.daemon", "true"));
        DEFAULT_BIND_HOST = properties.getProperty("jexposer.host", DEFAULT_HOST);
    }

    private final String className;
    private final String host;
    private final int port;
    private final boolean isAsync;

    private Args(String className, String host, int port, boolean isAsync) {
        this.className = className;
        this.host = host;
        this.port = port;
        this.isAsync = isAsync;
    }

    /**
     * Factory method for parsing parameters from string.
     * Accepted formats: {@code fully.qualified.ClassName@port[a]} or
     * {@code fully.qualified.ClassName@host:port[a]}.
     *
     * @param paramString agent argument string
     * @return parsed Args
     */
    public static Args compile(String paramString) {
        if (paramString == null || paramString.isBlank()) {
            throw new ParamsParsingException("Agent arguments must not be null or blank");
        }
        Matcher matcher = PARAM_PATTERN.matcher(paramString.trim());
        if (!matcher.matches()) {
            throw new ParamsParsingException("Invalid agent arguments: " + paramString);
        }
        String klassName = matcher.group("klass");
        String host = matcher.group("host");
        String resolvedHost = (host == null || host.isBlank()) ? DEFAULT_BIND_HOST : host;
        int port;
        try {
            port = Integer.parseInt(matcher.group("port"));
        } catch (NumberFormatException nfe) {
            throw new ParamsParsingException("Invalid port number in: " + paramString, nfe);
        }
        if (port < MIN_PORT || port > MAX_PORT) {
            throw new ParamsParsingException("Port must be between " + MIN_PORT + " and " + MAX_PORT + ", got: " + port);
        }
        boolean async = matcher.group("async") != null;
        return new Args(klassName, resolvedHost, port, async);
    }

    public String getClassName() {
        return className;
    }

    public String getHost() {
        return host;
    }

    public int getPort() {
        return port;
    }

    public boolean isAsync() {
        return isAsync;
    }

    public String getThreadName() {
        String suffix = (THREAD_NAME == null || THREAD_NAME.isBlank()) ? className : THREAD_NAME;
        return "JSON-RPC@" + suffix;
    }

    private static int parsePositiveInt(String raw, int fallback) {
        if (raw == null || raw.isBlank()) {
            return fallback;
        }
        try {
            int parsed = Integer.parseInt(raw.trim());
            return parsed > 0 ? parsed : fallback;
        } catch (NumberFormatException e) {
            return fallback;
        }
    }

    private static int parsePriority(String raw, int fallback) {
        if (raw == null || raw.isBlank()) {
            return fallback;
        }
        try {
            int parsed = Integer.parseInt(raw.trim());
            return Math.max(Thread.MIN_PRIORITY, Math.min(Thread.MAX_PRIORITY, parsed));
        } catch (NumberFormatException e) {
            return fallback;
        }
    }

    public static class ParamsParsingException extends RuntimeException {

        public ParamsParsingException() {
            super();
        }

        public ParamsParsingException(String message) {
            super(message);
        }

        public ParamsParsingException(String message, Throwable cause) {
            super(message, cause);
        }
    }
}
