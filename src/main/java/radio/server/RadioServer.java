package radio.server;

import radio.config.ConfigHandler;
import radio.config.LoggerConfig;
import radio.facade.RadioStationFacade;
import radio.handler.PageHandler;
import radio.handler.RequestHandler;
import radio.handler.StreamHandler;
import radio.http.HttpRequest;
import radio.http.HttpRequestParser;
import radio.http.HttpResponse;
import radio.handler.AdminHandler;

import java.io.IOException;
import java.net.ServerSocket;
import java.net.Socket;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.logging.Level;
import java.util.logging.Logger;

public class RadioServer {

    static {
        LoggerConfig.configure();
    }

    private static final Logger LOGGER = Logger.getLogger(RadioServer.class.getName());

    private final ConfigHandler config;
    private final RadioStationFacade facade;
    private final RequestRouter router;
    private final HttpRequestParser parser = new HttpRequestParser();

    private ServerSocket serverSocket;
    private ExecutorService executor;
    private volatile boolean running;

    public RadioServer() {
        this.config = new ConfigHandler();
        this.facade = new RadioStationFacade(config);
        this.router = new RequestRouter();
        router.register("/", new PageHandler("listener.html"));
        router.register("/stream", new StreamHandler(facade));
        router.registerPrefix("/admin", new AdminHandler(facade, config));
    }

    public void start() {
        try {
            serverSocket = new ServerSocket(config.getPort());
        } catch (IOException e) {
            LOGGER.severe("Не вдалося запустити сервер на порту " + config.getPort() + ": " + e.getMessage());
            return;
        }
        executor = Executors.newFixedThreadPool(config.getNumberOfThreads());
        facade.startBroadcast();
        running = true;
        new Thread(this::acceptLoop, "acceptor").start();
        LOGGER.info("Сервер запущено: http://localhost:" + config.getPort());
    }

    public void stop() {
        running = false;
        facade.stopBroadcast();
        try {
            if (serverSocket != null) {
                serverSocket.close();
            }
        } catch (IOException e) {
            LOGGER.warning("Помилка під час закриття серверного сокета: " + e.getMessage());
        }
        if (executor != null) {
            executor.shutdownNow();
        }
        LOGGER.info("Сервер зупинено");
    }

    private void acceptLoop() {
        while (running) {
            try {
                Socket client = serverSocket.accept();
                executor.submit(() -> handleConnection(client));
            } catch (IOException e) {
                if (running) {
                    LOGGER.warning("Помилка прийому підключення: " + e.getMessage());
                }
            }
        }
    }

    private void handleConnection(Socket socket) {
        boolean keepOpen = false;
        try {
            socket.setSoTimeout(10_000);
            HttpRequest request = parser.parse(socket.getInputStream());
            LOGGER.info(request.getMethod() + " " + request.getPath()
                    + " від " + socket.getInetAddress().getHostAddress());

            if (!"GET".equals(request.getMethod()) && !"POST".equals(request.getMethod())) {
                sendError(socket, 405, "Method Not Allowed");
                return;
            }

            RequestHandler handler = router.resolve(request.getPath());
            if (handler == null) {
                sendError(socket, 404, "Not Found");
                return;
            }
            keepOpen = handler.handle(request, socket);
        } catch (IOException e) {
            LOGGER.log(Level.FINE, "Підключення завершено: " + e.getMessage());
        } catch (RuntimeException e) {
            LOGGER.log(Level.WARNING, "Помилка обробки запиту: " + e);
            sendError(socket, 500, "Internal Server Error");
        } finally {
            if (!keepOpen) {
                closeQuietly(socket);
            }
        }
    }

    private void sendError(Socket socket, int code, String text) {
        try {
            HttpResponse.error(code, text).send(socket.getOutputStream());
        } catch (IOException ignored) {
        }
    }

    private void closeQuietly(Socket socket) {
        try {
            socket.close();
        } catch (IOException ignored) {
        }
    }
}