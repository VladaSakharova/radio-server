package radio.handler;

import radio.http.HttpRequest;
import radio.http.HttpResponse;

import java.io.IOException;
import java.io.InputStream;
import java.net.Socket;
import java.nio.charset.StandardCharsets;

public class PageHandler implements RequestHandler {

    private final String resourceName;

    public PageHandler(String resourceName) {
        this.resourceName = resourceName;
    }

    @Override
    public boolean handle(HttpRequest request, Socket socket) throws IOException {
        HttpResponse response;
        try (InputStream in = PageHandler.class.getClassLoader().getResourceAsStream(resourceName)) {
            if (in == null) {
                response = HttpResponse.error(404, "Not Found");
            } else {
                response = HttpResponse.html(new String(in.readAllBytes(), StandardCharsets.UTF_8));
            }
        }
        response.send(socket.getOutputStream());
        return false;
    }
}