package radio.http;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;

public class HttpResponse {

    private final int statusCode;
    private final String statusText;
    private final Map<String, String> headers = new LinkedHashMap<>();
    private byte[] body = new byte[0];

    public HttpResponse(int statusCode, String statusText) {
        this.statusCode = statusCode;
        this.statusText = statusText;
    }

    public static HttpResponse html(String html) {
        return new HttpResponse(200, "OK")
                .header("Content-Type", "text/html; charset=UTF-8")
                .body(html.getBytes(StandardCharsets.UTF_8));
    }

    public static HttpResponse json(String json) {
        return new HttpResponse(200, "OK")
                .header("Content-Type", "application/json; charset=UTF-8")
                .body(json.getBytes(StandardCharsets.UTF_8));
    }

    public static HttpResponse error(int code, String text) {
        String page = "<!DOCTYPE html><html><head><meta charset=\"UTF-8\"><title>" + code + "</title></head>"
                + "<body><h1>" + code + " " + text + "</h1></body></html>";
        return new HttpResponse(code, text)
                .header("Content-Type", "text/html; charset=UTF-8")
                .body(page.getBytes(StandardCharsets.UTF_8));
    }

    public static HttpResponse unauthorized() {
        return error(401, "Unauthorized")
                .header("WWW-Authenticate", "Basic realm=\"Radio Admin\"");
    }

    public static HttpResponse audioStream() {
        return new HttpResponse(200, "OK")
                .header("Content-Type", "audio/mpeg")
                .header("Cache-Control", "no-cache")
                .header("Accept-Ranges", "none");
    }

    public HttpResponse header(String name, String value) {
        headers.put(name, value);
        return this;
    }

    public HttpResponse body(byte[] body) {
        this.body = body;
        return this;
    }

    public int getStatusCode() {
        return statusCode;
    }

    public void send(OutputStream out) throws IOException {
        headers.put("Content-Length", String.valueOf(body.length));
        headers.put("Connection", "close");
        writeHead(out);
        out.write(body);
        out.flush();
    }

    public void sendHeaders(OutputStream out) throws IOException {
        headers.put("Connection", "close");
        writeHead(out);
        out.flush();
    }

    private void writeHead(OutputStream out) throws IOException {
        StringBuilder head = new StringBuilder();
        head.append("HTTP/1.1 ").append(statusCode).append(' ').append(statusText).append("\r\n");
        for (Map.Entry<String, String> entry : headers.entrySet()) {
            head.append(entry.getKey()).append(": ").append(entry.getValue()).append("\r\n");
        }
        head.append("\r\n");
        out.write(head.toString().getBytes(StandardCharsets.ISO_8859_1));
    }
}