package smtp.model;

import file.MailStorageService;
import lombok.Getter;
import smtp.util.SMTPCommandParser;
import lombok.extern.java.Log;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

@Log
public class ClientSessionState {
    @Getter
    private final ByteBuffer clientReadBuffer;
    private ClientSMTPState currentState;

    private String clientName;
    private String mailFromSender;
    private final List<String> rcptToRecipients = new ArrayList<>();
    private static final Set<String> validRecipients = Set.of(
            "abc@def.edu",
            "ghi@jkl.com",
            "nmo@pqr.gov",
            "stu@vwx.de"
    );
    private StringBuilder messageData = new StringBuilder();

    private MailStorageService filestorage = new MailStorageService();

    public enum ClientSMTPState {
        CONNECTED,
        WAITING_MAIL_FROM,
        WAITING_RCPT_TO,
        WAITING_DATA,
        RECEIVING_DATA,
        QUIT_SENT,
        CLOSING
    }

    public ClientSessionState(ByteBuffer clientReadBuffer) {
        this.clientReadBuffer = clientReadBuffer;
        this.currentState = ClientSMTPState.CONNECTED;
    }

    public void setCurrentState(ClientSMTPState currentState) {
        this.currentState = currentState;
        log.info("Client state changed to: " + currentState);
    }

    public List<String> processReadBuffer() {
        List<String> responses = new ArrayList<>();

        clientReadBuffer.flip();
        int lineStart = clientReadBuffer.position();

        try{
        while (clientReadBuffer.hasRemaining()) {
            byte b = clientReadBuffer.get();

            if (b == '\r') {
                if (clientReadBuffer.hasRemaining()) {
                    byte nextB = clientReadBuffer.get();
                    if (nextB == '\n') {
                        // found line ending \r\n
                        int lineEnd = clientReadBuffer.position() - 2;
                        int lineLength = lineEnd - lineStart;

                        if (lineLength >= 0) {
                            ByteBuffer lineBuffer = clientReadBuffer.duplicate().position(lineStart).limit(lineEnd);
                            byte[] lineBytes = new byte[lineLength];
                            lineBuffer.get(lineBytes);
                            String completeLine = new String(lineBytes, StandardCharsets.US_ASCII);

                            if (currentState == ClientSMTPState.RECEIVING_DATA) {
                                String dataResponse = processDataLine(completeLine);
                                if (dataResponse != null) {
                                    responses.add(dataResponse);
                                }
                            } else {
                                String commandResponse = processCommandLine(completeLine);
                                if (commandResponse != null) {
                                    responses.add(commandResponse);
                                }
                            }

                            lineStart = clientReadBuffer.position();

                        } else {
                            log.warning("Error processing line segment in buffer.");
                            responses.add("500 Internal server error\r\n");
                            return responses;
                        }

                    } else {
                        // found \r but not \n
                        clientReadBuffer.position(clientReadBuffer.position() - 1);
                        clientReadBuffer.position(clientReadBuffer.position() - 1);
                        break;
                    }
                } else {
                    // found \r as last last byte
                    clientReadBuffer.position(clientReadBuffer.position() - 1);
                    break;
                }
                }
            }
        } catch (IllegalArgumentException e) {
            responses.add("500 Syntax error, command unrecognized\r\n");
        } catch (Exception e) {
            responses.add("451 Requested action aborted: local error in processing\r\n");
        }

        clientReadBuffer.compact();

        return responses;
    }

    private String processCommandLine(String commandLine) {
        SMTPCommand command = SMTPCommandParser.parse(commandLine);
        log.info("Parsed command: " + command.getType() + " with args: '" + command.getArguments() + "'");

        SMTPCommandType commandType = command.getType();
        String arguments = command.getArguments();
        String response;

        switch (currentState) {
            case CONNECTED:
                if (commandType == SMTPCommandType.HELO) {
                    setCurrentState(ClientSMTPState.WAITING_MAIL_FROM);
                    clientName = arguments;
                    response = "250 " + (arguments != null && !arguments.isBlank() ? arguments : "localhost") + "\r\n";
                } else if (commandType == SMTPCommandType.QUIT) {
                    setCurrentState(ClientSMTPState.QUIT_SENT);
                    response = "221 Tschau Kakao\r\n";
                } else if (commandType == SMTPCommandType.HELP) {

                    response = getHelp(arguments);

                } else {
                    response = "503 Bad sequence of commands\r\n";
                }
                break;

            case WAITING_MAIL_FROM:
                if (commandType == SMTPCommandType.MAIL_FROM) {
                    if (arguments != null && !arguments.isBlank()) {
                        mailFromSender = arguments;
                        rcptToRecipients.clear();
                        messageData = new StringBuilder();
                        setCurrentState(ClientSMTPState.WAITING_RCPT_TO);
                        response = "250 Ok\r\n";
                    } else {
                        response = "501 Syntax error in parameters or arguments\r\n";
                    }
                } else if (commandType == SMTPCommandType.QUIT) {
                    setCurrentState(ClientSMTPState.QUIT_SENT);
                    response = "221 Tschau Kakao\r\n";
                } else if (commandType == SMTPCommandType.HELP) {

                    response = getHelp(arguments);

                } else {
                    response = "503 Bad sequence of commands\r\n";
                }
                break;

            case WAITING_RCPT_TO:
                if (commandType == SMTPCommandType.RCPT_TO) {
                    if (arguments != null && !arguments.isBlank()) {
                        if (validRecipients.contains(arguments)) {
                            if (!rcptToRecipients.contains(arguments)) {
                                rcptToRecipients.add(arguments);
                                response = "250 Ok\r\n";
                            } else {
                                response = "550 duplicate recipient not allowed\r\n";
                            }
                        } else {
                            response = "550 recipient not found: unknown recipient\r\n";
                        }
                    } else {
                        response = "501 Syntax error in parameters or arguments\r\n";
                    }
                } else if (commandType == SMTPCommandType.DATA) {
                    if (!rcptToRecipients.isEmpty()) {
                        setCurrentState(ClientSMTPState.RECEIVING_DATA);
                        response = "354 Start mail input; end with <CRLF>.<CRLF>\r\n";
                        messageData = new StringBuilder();
                    } else {
                        response = "554 No valid recipients\r\n";
                    }
                } else if (commandType == SMTPCommandType.QUIT) {
                    setCurrentState(ClientSMTPState.QUIT_SENT);
                    response = "221 Tschau Kakao\r\n";
                } else if (commandType == SMTPCommandType.HELP) {

                    response = getHelp(arguments);

                } else {
                    response = "503 Bad sequence of commands\r\n";
                }
                break;

            case QUIT_SENT, CLOSING:
                response = null;
                break;

            default:
                response = "500 Internal server error (unknown state)\r\n";
                log.severe("Client in unknown state: " + currentState + " received command: " + commandLine);
                break;
        }

        return response;
    }

    private String getHelp(String arguments) {
        return switch (arguments) {
            case null -> "214 Supported commands: HELO, MAIL FROM, RCPT TO, DATA, HELP, QUIT\r\n";
            case "HELO" -> "214 HELO <hostname>: identify yourself to the server\r\n";
            case "MAIL", "MAIL FROM" -> "214 MAIL FROM:<address>: specify sender\r\n";
            case "RCPT", "RCPT TO" -> "214 RCPT TO:<address>: specify recipient\r\n";
            case "DATA" -> "214 DATA: send email body, end with <CRLF>.<CRLF>\r\n";
            case "QUIT" -> "214 QUIT: terminate the session\r\n";
            default -> "502 Command not implemented or wrong spelling\r\n";
        };
    }

    private String processDataLine(String dataLine) {
        if (".".equals(dataLine.strip())) {
            log.info("End of DATA detected.");


            //Store data after DATA successfully terminated
            try {
                filestorage.storeMessage(clientName, mailFromSender, rcptToRecipients, messageData.toString());
            } catch (IOException e) {
                throw new RuntimeException(e);
            }

            resetTransactionState();
            setCurrentState(ClientSMTPState.WAITING_MAIL_FROM);
            return "250 Ok: message queued\r\n";
        } else {
            messageData.append(dataLine).append("\n");
            return null;
        }
    }

    public boolean isQuitSent() {
        return currentState == ClientSMTPState.QUIT_SENT;
    }

    private void resetTransactionState() {
        mailFromSender = null;
        rcptToRecipients.clear();
        messageData = new StringBuilder();
        log.info("Transaction state reset.");
    }
}