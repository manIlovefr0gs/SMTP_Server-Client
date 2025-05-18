package smtp;

import lombok.extern.java.Log;
import smtp.model.ClientSessionState;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.ByteBuffer;
import java.nio.channels.SelectionKey;
import java.nio.channels.Selector;
import java.nio.channels.ServerSocketChannel;
import java.nio.channels.SocketChannel;
import java.nio.charset.StandardCharsets;
import java.util.Iterator;
import java.util.List;
import java.util.Set;

@Log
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

            log.info("Server started on port:" + listenAddress.getPort());

            while (!Thread.currentThread().isInterrupted()) {
                this.selector.select();

                Set<SelectionKey> selectedKeys = this.selector.selectedKeys();
                Iterator<SelectionKey> keyIterator = selectedKeys.iterator();

                while (keyIterator.hasNext()) {
                    SelectionKey key = keyIterator.next();

                    keyIterator.remove();

                    if (!key.isValid()) {
                        continue;
                    }

                    if (key.isAcceptable()) {
                        log.info("Acceptable event detected");
                        acceptConnection(key);
                    } else if (key.isReadable()) {
                        log.info("Readable event detected");
                        readData(key);
                    }
                }
            }

        } catch (IOException e) {
            log.severe("Server exception: " + e.getMessage());
            e.printStackTrace();
        } finally {
            log.info("Server shutting down.");
        }
    }

    private void acceptConnection(SelectionKey key) throws IOException {
        try (ServerSocketChannel serverChannel = (ServerSocketChannel) key.channel()) {
            SocketChannel clientChannel = serverChannel.accept();

            clientChannel.configureBlocking(false);
            InetSocketAddress remoteAddress = (InetSocketAddress) clientChannel.getRemoteAddress();
            log.info("Accepted connection from " + remoteAddress);

            SelectionKey clientKey = clientChannel.register(this.selector, SelectionKey.OP_READ);
            ByteBuffer clientReadBuffer = ByteBuffer.allocate(1024);
            clientKey.attach(new ClientSessionState(clientReadBuffer));

            String greeting = "220 SMTP Server Hausaufgabe\r\n";
            ByteBuffer greetingBuffer = ByteBuffer.wrap(greeting.getBytes(StandardCharsets.US_ASCII));
            while (greetingBuffer.hasRemaining()) {
                clientChannel.write(greetingBuffer);
            }
            log.info("Sent to " + remoteAddress + ": " + greeting.replace("\r\n", "<CRLF>\n"));

        } catch (IOException e) {
            log.severe("Server exception: " + e.getMessage());
            e.printStackTrace();
        }
    }

    private void readData(SelectionKey key) throws IOException {
        SocketChannel clientChannel = (SocketChannel) key.channel();
        ClientSessionState clientState = (ClientSessionState) key.attachment();
        ByteBuffer readBuffer = clientState.getClientReadBuffer();

        if (readBuffer == null) {
            log.severe("Error: No buffer attached to key for " + clientChannel.getRemoteAddress());
            closeClientChannel(clientChannel, key);
            return;
        }

        int bytesRead = clientChannel.read(readBuffer);

        if (bytesRead == -1) {
            // connection closed by client
            InetSocketAddress remoteAddress = (InetSocketAddress) clientChannel.getRemoteAddress();
            log.info("Connection closed by client: " + remoteAddress);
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
                    log.info("Sent to " + clientChannel.getRemoteAddress() + ": " + response.replace("\r\n", "<CRLF>\n"));
                }
            }

            if (clientState.isQuitSent()) {
                log.info("Closing connection for " + clientChannel.getRemoteAddress() + " after QUIT.");
                closeClientChannel(clientChannel, key);
            }
        }
    }

    private void closeClientChannel(SocketChannel clientChannel, SelectionKey key) {
        try {
            clientChannel.close();
            key.cancel();
        } catch (IOException e) {
            log.severe("Error closing client channel: " + e.getMessage());
            e.printStackTrace();
        }
    }

    public static void main(String[] args) {
        int port = DEFAULT_PORT;
        if (args.length > 0) {
            try {
                port = Integer.parseInt(args[0]);
            } catch (NumberFormatException e) {
                log.severe("Invalid port argument. Using default port " + DEFAULT_PORT);
            }
        }

        try {
            SMTPServer server = new SMTPServer(port);
            server.startServer();
        } catch (IOException e) {
            log.severe("Failed to start server: " + e.getMessage());
            e.printStackTrace();
        }
    }
}