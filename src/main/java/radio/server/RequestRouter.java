package radio.server;

import radio.handler.RequestHandler;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;

public class RequestRouter {

    private final Map<String, RequestHandler> exactRoutes = new HashMap<>();
    private final Map<String, RequestHandler> prefixRoutes = new LinkedHashMap<>();

    public void register(String path, RequestHandler handler) {
        exactRoutes.put(path, handler);
    }


    public void registerPrefix(String prefix, RequestHandler handler) {
        prefixRoutes.put(prefix, handler);
    }

    public RequestHandler resolve(String path) {
        RequestHandler handler = exactRoutes.get(path);
        if (handler != null) {
            return handler;
        }
        for (Map.Entry<String, RequestHandler> entry : prefixRoutes.entrySet()) {
            String prefix = entry.getKey();
            if (path.equals(prefix) || path.startsWith(prefix + "/")) {
                return entry.getValue();
            }
        }
        return null;
    }
}