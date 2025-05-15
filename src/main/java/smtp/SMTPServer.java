package smtp;

import smtp.model.ClientSessionState;
import smtp.model.SMTPCommand;
import smtp.util.SMTPCommandParser;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.ByteBuffer;
import java.nio.channels.SelectionKey;
import java.nio.channels.Selector;
import java.nio.channels.ServerSocketChannel;
import java.nio.channels.SocketChannel;
import java.nio.charset.StandardCharsets;
import java.util.Iterator;
import java.util.Set;
import java.util.List;

public class SMTPServer {
    private Selector selector;
    private final InetSocketAddress listenAddress;
    private static final int DEFAULT_PORT = 8025;

    public SMTPServer(int port) throws IOException {
        this.listenAddress = new InetSocketAddress(port);
    }

    public void startServer() {
        try (
                Selector selector = Selector.open();
                ServerSocketChannel serverChannel = ServerSocketChannel.open()
        ) {
            this.selector = selector;

            serverChannel.configureBlocking(false);
            serverChannel.bind(listenAddress);

            serverChannel.register(this.selector, SelectionKey.OP_ACCEPT);


            System.out.println("Server started on port " + listenAddress.getPort());// TODO: replacen mit lombok, sry lovis

            while (!Thread.currentThread().isInterrupted()) {
                this.selector.select();

                Set<SelectionKey> selectedKeys = this.selector.selectedKeys();
                Iterator<SelectionKey> keyIterator = selectedKeys.iterator();

                while (keyIterator.hasNext()) { //TODO: needs work
                    SelectionKey key = keyIterator.next();

                    keyIterator.remove();

                    if (!key.isValid()) {
                        continue;
                    }

                    if (key.isAcceptable()) {
                        System.out.println("Acceptable event detected"); //TODO: siehe oben
                        acceptConnection(key);
                    } else if (key.isReadable()) {
                        System.out.println("Readable event detected"); // TODO: siehe oben
                        readData(key);
                    }
                }
            }

        } catch (IOException e) {
            System.err.println("Server exception: " + e.getMessage()); // TODO: siehe oben
            e.printStackTrace();
        } finally {
            System.out.println("Server shutting down."); // TODO: siehe oben
        }
    }

    private void acceptConnection(SelectionKey key) throws IOException {
        try (ServerSocketChannel serverChannel = (ServerSocketChannel) key.channel()) {
            SocketChannel clientChannel = serverChannel.accept();

            clientChannel.configureBlocking(false);
            InetSocketAddress remoteAddress = (InetSocketAddress) clientChannel.getRemoteAddress();
            System.out.println("Accepted connection from " + remoteAddress);

            SelectionKey clientKey = clientChannel.register(this.selector, SelectionKey.OP_READ);
            ByteBuffer clientReadBuffer = ByteBuffer.allocate(1024);
            clientKey.attach(new ClientSessionState(clientReadBuffer));

            String greeting = "220 SMTP Server Hausaufgabe\r\n";
            ByteBuffer greetingBuffer = ByteBuffer.wrap(greeting.getBytes(StandardCharsets.US_ASCII));
            while (greetingBuffer.hasRemaining()) {
                clientChannel.write(greetingBuffer);
            }
            System.out.print("Sent to " + remoteAddress + ": " + greeting.replace("\r\n", "<CRLF>\n"));

        } catch (IOException e) {
            System.err.println("Server exception: " + e.getMessage()); // TODO: siehe oben
            e.printStackTrace();
        }
    }

    private void readData(SelectionKey key) throws IOException {
        SocketChannel clientChannel = (SocketChannel) key.channel();
        ClientSessionState clientState = (ClientSessionState) key.attachment();
        ByteBuffer readBuffer = clientState.getClientReadBuffer();

        if (readBuffer == null) {
            System.err.println("Error: No buffer attached to key for " + clientChannel.getRemoteAddress()); // TODO: siehe oben
            closeClientChannel(clientChannel, key);
            return;
        }

        int bytesRead = clientChannel.read(readBuffer);

        if (bytesRead == -1) {
            // connection closed by client
            InetSocketAddress remoteAddress = (InetSocketAddress) clientChannel.getRemoteAddress();
            System.out.println("Connection closed by client: " + remoteAddress); // TODO: siehe oben
            closeClientChannel(clientChannel, key);
            return;
        }

        if (bytesRead > 0) {
            List<String> responses = clientState.processReadBuffer();

            for (String response : responses) {
                if (response != null) {
                    ByteBuffer writeBuffer = ByteBuffer.wrap(response.getBytes(StandardCharsets.US_ASCII));
                    while (writeBuffer.hasRemaining()) {
                        clientChannel.write(writeBuffer);
                    }
                    System.out.print("Sent to " + clientChannel.getRemoteAddress() + ": " + response.replace("\r\n", "<CRLF>\n"));
                }
            }

            if (clientState.isQuitSent()) {
                System.out.println("Closing connection for " + clientChannel.getRemoteAddress() + " after QUIT.");
                closeClientChannel(clientChannel, key);
            }
        }
    }

    private void closeClientChannel(SocketChannel clientChannel, SelectionKey key) {
        try {
            clientChannel.close();
            key.cancel();
        } catch (IOException e) {
            System.err.println("Error closing client channel: " + e.getMessage()); // TODO: siehe oben
            e.printStackTrace();
        }
    }

    public static void main(String[] args) {
        int port = DEFAULT_PORT;
        if (args.length > 0) {
            try {
                port = Integer.parseInt(args[0]);
            } catch (NumberFormatException e) {
                System.err.println("Invalid port argument. Using default port " + DEFAULT_PORT);
            }
        }

        try {
            SMTPServer server = new SMTPServer(port);
            server.startServer();
        } catch (IOException e) {
            System.err.println("Failed to start server: " + e.getMessage());
            e.printStackTrace();
        }
    }
}