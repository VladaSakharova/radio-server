package radio.handler;

import radio.http.HttpRequest;

import java.io.IOException;
import java.net.Socket;

public interface RequestHandler {

    boolean handle(HttpRequest request, Socket socket) throws IOException;
}