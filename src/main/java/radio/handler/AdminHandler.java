package radio.handler;

import radio.config.ConfigHandler;
import radio.facade.RadioStationFacade;
import radio.http.HttpRequest;
import radio.http.HttpResponse;
import radio.http.Json;
import radio.playlist.Track;
import radio.stats.Listener;

import java.io.IOException;
import java.io.InputStream;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Map;

public class AdminHandler implements RequestHandler {

    private final RadioStationFacade facade;
    private final String login;
    private final String password;

    public AdminHandler(RadioStationFacade facade, ConfigHandler config) {
        this.facade = facade;
        this.login = config.getAdminLogin();
        this.password = config.getAdminPassword();
    }

    @Override
    public boolean handle(HttpRequest request, Socket socket) throws IOException {
        HttpResponse response;
        if (!isAuthorized(request)) {
            response = HttpResponse.unauthorized();
        } else {
            response = route(request);
        }
        response.send(socket.getOutputStream());
        return false;
    }

    private HttpResponse route(HttpRequest request) throws IOException {
        String path = request.getPath();
        boolean get = "GET".equals(request.getMethod());
        boolean post = "POST".equals(request.getMethod());

        if (get && path.equals("/admin")) {
            return page();
        }
        if (get && path.equals("/admin/data")) {
            return HttpResponse.json(buildData());
        }
        if (post) {
            return handleAction(path, request);
        }
        return HttpResponse.error(404, "Not Found");
    }

    private HttpResponse handleAction(String path, HttpRequest request) {
        String body = request.getBody();
        try {
            switch (path) {
                case "/admin/skip" -> facade.skipTrack();
                case "/admin/stop" -> facade.stopBroadcast();
                case "/admin/start" -> facade.startBroadcast();
                case "/admin/playlist/save" -> {
                    List<String> lines = nonBlankLines(body);
                    if (lines.size() < 2) {
                        return HttpResponse.error(400, "Bad Request");
                    }
                    facade.savePlaylist(lines.get(0), lines.subList(1, lines.size()));
                }
                case "/admin/playlist/activate" -> facade.activatePlaylist(body.trim());
                case "/admin/playlist/delete" -> facade.deletePlaylist(body.trim());
                case "/admin/rescan" -> facade.rescanLibrary();
                default -> {
                    return HttpResponse.error(404, "Not Found");
                }
            }
        } catch (IllegalArgumentException e) {
            return HttpResponse.error(400, "Bad Request");
        } catch (IllegalStateException e) {
            return HttpResponse.error(409, "Conflict");
        }
        return HttpResponse.json("{\"ok\":true}");
    }

    private List<String> nonBlankLines(String text) {
        List<String> lines = new ArrayList<>();
        for (String line : text.split("\\R")) {
            if (!line.isBlank()) {
                lines.add(line.trim());
            }
        }
        return lines;
    }

    private HttpResponse page() throws IOException {
        try (InputStream in = AdminHandler.class.getClassLoader().getResourceAsStream("admin.html")) {
            if (in == null) {
                return HttpResponse.error(404, "Not Found");
            }
            return HttpResponse.html(new String(in.readAllBytes(), StandardCharsets.UTF_8));
        }
    }

    private String buildData() {
        Track current = facade.getCurrentTrack();
        String active = facade.getActivePlaylistName();

        StringBuilder json = new StringBuilder("{");
        json.append("\"broadcasting\":").append(facade.isBroadcasting());
        json.append(",\"currentTrack\":").append(Json.quote(current == null ? "" : current.toString()));
        json.append(",\"activePlaylist\":").append(Json.quote(active == null ? "" : active));

        json.append(",\"listeners\":[");
        boolean first = true;
        for (Listener listener : facade.getListeners()) {
            if (!first) {
                json.append(',');
            }
            long seconds = Duration.between(listener.getConnectedAt(), Instant.now()).getSeconds();
            json.append("{\"address\":").append(Json.quote(listener.getAddress()))
                    .append(",\"bitrate\":").append(listener.getBitrate())
                    .append(",\"seconds\":").append(seconds).append('}');
            first = false;
        }
        json.append(']');

        json.append(",\"stats\":").append(facade.getStatistics().toJson());

        json.append(",\"playlists\":[");
        first = true;
        for (Map.Entry<String, List<Track>> entry : facade.getPlaylists().entrySet()) {
            if (!first) {
                json.append(',');
            }
            json.append("{\"name\":").append(Json.quote(entry.getKey()))
                    .append(",\"active\":").append(entry.getKey().equals(active))
                    .append(",\"files\":[");
            boolean firstFile = true;
            for (Track track : entry.getValue()) {
                if (!firstFile) {
                    json.append(',');
                }
                json.append(Json.quote(track.getFileName()));
                firstFile = false;
            }
            json.append("]}");
            first = false;
        }
        json.append(']');

        json.append(",\"library\":[");
        first = true;
        for (Track track : facade.getLibrary()) {
            if (!first) {
                json.append(',');
            }
            json.append("{\"file\":").append(Json.quote(track.getFileName()))
                    .append(",\"artist\":").append(Json.quote(track.getArtist()))
                    .append(",\"title\":").append(Json.quote(track.getTitle()))
                    .append(",\"duration\":").append(track.getDurationSec()).append('}');
            first = false;
        }
        json.append("]}");
        return json.toString();
    }

    private boolean isAuthorized(HttpRequest request) {
        String header = request.getHeader("authorization");
        if (header == null || !header.regionMatches(true, 0, "Basic ", 0, 6)) {
            return false;
        }
        String decoded;
        try {
            decoded = new String(Base64.getDecoder().decode(header.substring(6).trim()), StandardCharsets.UTF_8);
        } catch (IllegalArgumentException e) {
            return false;
        }
        int colon = decoded.indexOf(':');
        if (colon < 0) {
            return false;
        }
        boolean loginMatches = same(decoded.substring(0, colon), login);
        boolean passwordMatches = same(decoded.substring(colon + 1), password);
        return loginMatches && passwordMatches;
    }

    private boolean same(String a, String b) {
        return MessageDigest.isEqual(a.getBytes(StandardCharsets.UTF_8), b.getBytes(StandardCharsets.UTF_8));
    }
}