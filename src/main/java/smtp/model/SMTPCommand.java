package smtp.model;

public class SMTPCommand {
    private final SMTPCommandType type;
    private final String arguments;


    public SMTPCommand(SMTPCommandType type, String arguments) {
        this.type = type;
        this.arguments = arguments;
    }

    public SMTPCommandType getType() {
        return type;
    }

    public String getArguments() {
        return arguments;
    }
}
