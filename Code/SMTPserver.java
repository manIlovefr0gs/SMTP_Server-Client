import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.ByteBuffer;
import java.nio.channels.*;
import java.util.Iterator;

public class SmtpServer {
    private static final Map<SocketChannel, ClientSession> sessions = new HashMap<>();

    public static void main(String[] args) throws IOException {
        Selector selector = Selector.open();                                    // open new socket
        ServerSocketChannel servSock = ServerSocketChannel.open();
        servSock.configureBlocking(false);
        servSock.socket().bind(new InetSocketAddress(6332));
        servSock.register(selector, SelectionKey.OP_ACCEPT);

        ClientSession session = new ClientSession();                            // sessions trackt den Zustand und übertragende Daten vom Client
        sessions.put(client, session);


        System.out.println("EchoServer läuft auf Port 6332...");

        while(true) {                                                           // Main Loop
            if(selector.select() == 0) /* blocking */
                continue;
            Set<SelectionKey> selectedKeys = selector.selectedKeys();
            Iterator<SelectionKey> iter = selectedKeys.iterator();
            while(iter.hasNext()) {
                SelectionKey key = iter.next();

                if (key.isAcceptable()) {                              // Das heißt der Socket kann angenommen werden
                    ServerSocketChannel server = (ServerSocketChannel) key.channel();
                    SocketChannel client = server.accept();
                    client.configureBlocking(false);
                    client.register(selector, SelectionKey.OP_READ);

                    ClientSession session = sessions.get(client);

                    // Begrüßungsnachricht nach RFC 821 (ASCII)
                    String welcome = "220 SMTP Server Service Ready\r\n";
                    client.write(ByteBuffer.wrap(welcome.getBytes("US-ASCII")));
                }

                if (key.isReadable()) {                                 // Das heißt auf Socket liegen lesbare Daten
                    SocketChannel client = (SocketChannel) key.channel();
                    ByteBuffer buffer = ByteBuffer.allocate(1024);
                    int bytesRead = client.read(buffer);

                    if(bytesRead == -1) {                               // Client hat Verbindung geschlossen,
                        client.close();                                 // wir schließen unsere auch
                    }
                    if(bytesRead > 0) {                                 // Client schickt Daten
                        buffer.flip();

                        byte[] data = new byte[buffer.limit()];
                        buffer.get(data);
                        String input = new String(data, "US-ASCII");    // Daten in input gespeichert.
                                                                        // Nun können wir den Befehl des Client überprüfen.

                        if (input.startsWith("HELP")) {                 // Help dat clueless man!! :<
                            /* do something */
                        }

                        if (input.startsWith("HELO ")) {
                            /* - schicken unseren eigenen Hostnamen an den Client zur Identifikation
                               - identifiziere Client, also muss nach "HELO " noch was stehen.
                               - speicher den Hostname in session:
                                    - keine weiteren sessions mit gleichem Host
                                    - session ist in default state, ohne weitere Informationen und nur Helo-Zustand true
                               - schicken ein OK
                            */
                            String hostname = input.substring(5).trim();

                            ClientSession session = sessions.get(client);
                            if (session == null) {
                                session = new ClientSession();
                            } else {
                                // Reset alles außer der Verbindung
                                session.mailFrom = null;
                                session.rcptTo.clear();
                                session.collectingData = false;
                                session.messageBody.setLength(0);
                            }

                            session.heloHostname = hostname;
                            sessions.put(client, session);

                            client.write(ByteBuffer.wrap(("250 SMTP Server \r\n").getBytes("US-ASCII")));
                        }

                        if (input.startsWith("MAIL FROM: ")) {
                            /* do something */
                        }

                        if (input.startsWith("RCPT TO: ")) {
                            /* do something */
                        }

                        if (input.startsWith("DATA")) {
                            /* do something */
                        }

                        if (input.startsWith("QUIT")) {
                            /* do something */
                            //sessions.remove(client);
                        }

                    }

                }


                iter.remove();
            }
        }

    }
}
