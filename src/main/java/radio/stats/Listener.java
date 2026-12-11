package radio.stats;

import java.io.IOException;
import java.io.OutputStream;
import java.net.Socket;
import java.time.Instant;

public class Listener {

    private final Socket socket;
    private final OutputStream out;
    private final int bitrate;
    private final String address;
    private final Instant connectedAt;

    public Listener(Socket socket, int bitrate) throws IOException {
        this.socket = socket;
        this.out = socket.getOutputStream();
        this.bitrate = bitrate;
        this.address = socket.getInetAddress().getHostAddress();
        this.connectedAt = Instant.now();
        socket.setTcpNoDelay(true);
    }

    public void write(byte[] data, int length) throws IOException {
        out.write(data, 0, length);
        out.flush();
    }

    public void close() {
        try {
            socket.close();
        } catch (IOException ignored) {
        }
    }

    public int getBitrate() {
        return bitrate;
    }

    public String getAddress() {
        return address;
    }

    public Instant getConnectedAt() {
        return connectedAt;
    }
}