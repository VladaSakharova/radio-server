package radio.http;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;

public class HttpRequestParser {

    private static final int MAX_BODY_SIZE = 64 * 1024;

    public HttpRequest parse(InputStream input) throws IOException {
        BufferedReader reader = new BufferedReader(
                new InputStreamReader(input, StandardCharsets.ISO_8859_1));

        String requestLine = reader.readLine();
        if (requestLine == null || requestLine.isBlank()) {
            throw new IOException("Порожній запит");
        }

        String[] parts = requestLine.split(" ");
        if (parts.length < 2) {
            throw new IOException("Некоректний рядок запиту: " + requestLine);
        }

        String method = parts[0];
        String target = parts[1];

        String path = target;
        Map<String, String> queryParams = new HashMap<>();
        int questionMark = target.indexOf('?');
        if (questionMark >= 0) {
            path = target.substring(0, questionMark);
            queryParams = parseQuery(target.substring(questionMark + 1));
        }

        Map<String, String> headers = new HashMap<>();
        String line;
        while ((line = reader.readLine()) != null && !line.isEmpty()) {
            int colon = line.indexOf(':');
            if (colon > 0) {
                headers.put(line.substring(0, colon).trim().toLowerCase(),
                        line.substring(colon + 1).trim());
            }
        }

        String body = readBody(reader, headers.get("content-length"));
        return new HttpRequest(method, path, queryParams, headers, body);
    }

    private String readBody(BufferedReader reader, String lengthHeader) throws IOException {
        if (lengthHeader == null) {
            return "";
        }
        int length;
        try {
            length = Integer.parseInt(lengthHeader.trim());
        } catch (NumberFormatException e) {
            throw new IOException("Некоректний Content-Length");
        }
        if (length < 0 || length > MAX_BODY_SIZE) {
            throw new IOException("Недопустимий розмір тіла запиту");
        }
        if (length == 0) {
            return "";
        }

        char[] chars = new char[length];
        int total = 0;
        while (total < length) {
            int read = reader.read(chars, total, length - total);
            if (read == -1) {
                throw new IOException("Тіло запиту обірване");
            }
            total += read;
        }
        byte[] bytes = new String(chars).getBytes(StandardCharsets.ISO_8859_1);
        return new String(bytes, StandardCharsets.UTF_8);
    }

    private Map<String, String> parseQuery(String raw) {
        Map<String, String> result = new HashMap<>();
        for (String pair : raw.split("&")) {
            if (pair.isEmpty()) {
                continue;
            }
            int equals = pair.indexOf('=');
            String key = equals >= 0 ? pair.substring(0, equals) : pair;
            String value = equals >= 0 ? pair.substring(equals + 1) : "";
            result.put(URLDecoder.decode(key, StandardCharsets.UTF_8),
                    URLDecoder.decode(value, StandardCharsets.UTF_8));
        }
        return result;
    }
}