package radio;

import radio.server.RadioServer;

public class Main {

    public static void main(String[] args) {
        RadioServer server = new RadioServer();
        Runtime.getRuntime().addShutdownHook(new Thread(server::stop));
        server.start();
    }
}