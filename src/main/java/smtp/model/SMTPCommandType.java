package smtp.model;

import java.util.Arrays;
import java.util.EnumSet;
import java.util.Set;

public enum SMTPCommandType {
    HELO("HELO"), //
    MAIL_FROM("MAIL FROM:"), //
    RCPT_TO("RCPT TO:"), //
    DATA("DATA"), //
    QUIT("QUIT"), //
    HELP("HELP");

    public final String commandString;

    SMTPCommandType(String commandString) {
        this.commandString = commandString;
    }

    public Set<SMTPCommandType> allowedNext() {
        return switch (this) {
            case HELO -> EnumSet.of(MAIL_FROM, HELP, QUIT);
            case MAIL_FROM -> EnumSet.of(RCPT_TO, HELP, QUIT);
            case RCPT_TO -> EnumSet.of(RCPT_TO, DATA, HELP, QUIT);
            case DATA -> EnumSet.of(QUIT, HELP);
            case HELP -> EnumSet.of(HELO, MAIL_FROM, RCPT_TO, DATA, QUIT);
            case QUIT -> Set.of();
        };
    }

    public static SMTPCommandType from(String line) {
        final String trimmed = line.strip().toUpperCase();
        return Arrays.stream(values()) //
                .filter(type -> trimmed.startsWith(type.commandString)) //
                .findFirst() //
                .orElseThrow(() -> new IllegalArgumentException(line));
    }
}
