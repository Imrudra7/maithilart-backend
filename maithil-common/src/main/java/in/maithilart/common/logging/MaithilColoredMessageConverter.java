package in.maithilart.common.logging;

import ch.qos.logback.classic.pattern.MessageConverter;
import ch.qos.logback.classic.spi.ILoggingEvent;

/**
 * Console-only Logback converter that colorizes standardized MaithilArt API and
 * method-travel logs while leaving file appenders completely ANSI-clean via %msg.
 */
public class MaithilColoredMessageConverter extends MessageConverter {

    private static final String RESET = "\u001B[0m";
    private static final String BOLD_RED = "\u001B[1;31m";
    private static final String BOLD_GREEN = "\u001B[1;32m";
    private static final String BOLD_YELLOW = "\u001B[1;33m";
    private static final String BOLD_BLUE = "\u001B[1;34m";
    private static final String BOLD_CYAN = "\u001B[1;36m";
    private static final String CYAN = "\u001B[36m";
    private static final String GREEN = "\u001B[32m";
    private static final String YELLOW = "\u001B[33m";
    private static final String MAGENTA = "\u001B[35m";
    private static final String DIM = "\u001B[2m";

    @Override
    public String convert(ILoggingEvent event) {
        String msg = event.getFormattedMessage();
        if (msg == null || msg.isEmpty()) {
            return "";
        }

        if (msg.contains("==> API IN ")) {
            return BOLD_BLUE + msg + RESET;
        }
        if (msg.contains("<== API OUT ")) {
            if (msg.contains("status=5") || msg.contains("[ERROR]")) {
                return BOLD_RED + msg + RESET;
            }
            if (msg.contains("[SLOW]") || msg.contains("status=4")) {
                return BOLD_YELLOW + msg + RESET;
            }
            return BOLD_GREEN + msg + RESET;
        }
        if (msg.contains("[ERROR] ")) {
            return BOLD_RED + msg + RESET;
        }
        if (msg.contains("--> ENTER ") || msg.contains("|-> ENTER ")) {
            return colorizeTag(msg, "ENTER ", BOLD_CYAN, CYAN);
        }
        if (msg.contains("<-- EXIT ") || msg.contains("<-| EXIT ")) {
            String arrowColor = msg.contains("[SLOW]") ? BOLD_YELLOW : GREEN;
            return colorizeTag(msg, "EXIT ", arrowColor, msg.contains("[SLOW]") ? YELLOW : MAGENTA);
        }
        return msg;
    }

    private String colorizeTag(String msg, String tag, String headColor, String payloadColor) {
        int idx = msg.indexOf(tag);
        if (idx < 0) {
            return headColor + msg + RESET;
        }
        int split = msg.indexOf(" | ", idx);
        if (split < 0) {
            return headColor + msg + RESET;
        }
        String prefix = msg.substring(0, split);
        String tail = msg.substring(split);
        return headColor + prefix + RESET + DIM + " |" + RESET + payloadColor + tail.substring(2) + RESET;
    }
}
