package radio.handler;

import radio.facade.RadioStationFacade;
import radio.http.HttpRequest;
import radio.http.HttpResponse;

import java.io.IOException;
import java.net.Socket;

public class StreamHandler implements RequestHandler {

    private final RadioStationFacade facade;

    public StreamHandler(RadioStationFacade facade) {
        this.facade = facade;
    }

    @Override
    public boolean handle(HttpRequest request, Socket socket) throws IOException {
        if (!facade.isBroadcasting()) {
            HttpResponse.error(503, "Service Unavailable").send(socket.getOutputStream());
            return false;
        }

        int bitrate;
        String parameter = request.getQueryParam("bitrate");
        if (parameter == null || parameter.isBlank()) {
            bitrate = facade.getDefaultBitrate();
        } else {
            try {
                bitrate = Integer.parseInt(parameter.trim());
            } catch (NumberFormatException e) {
                HttpResponse.error(400, "Bad Request").send(socket.getOutputStream());
                return false;
            }
        }

        if (!facade.supportsBitrate(bitrate)) {
            HttpResponse.error(404, "Not Found").send(socket.getOutputStream());
            return false;
        }

        HttpResponse.audioStream().sendHeaders(socket.getOutputStream());
        facade.handleNewConnection(socket, bitrate);
        return true;
    }
}