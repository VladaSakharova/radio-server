package radio.config;

import java.util.Arrays;
import java.util.List;

public class ConfigHandler {

    private final ConfigReader reader;

    public ConfigHandler() {
        this("data.properties");
    }

    public ConfigHandler(String resourceName) {
        this.reader = new ConfigReader(resourceName);
    }

    public int getPort() {
        return Integer.parseInt(reader.get("port"));
    }

    public int getNumberOfThreads() {
        return Integer.parseInt(reader.get("numberOfThreads", "20"));
    }

    public String getMusicFolder() {
        return reader.get("musicFolder");
    }

    public List<Integer> getBitrates() {
        return Arrays.stream(reader.get("bitrates").split(","))
                .map(String::trim)
                .map(Integer::parseInt)
                .toList();
    }

    public int getDefaultBitrate() {
        return Integer.parseInt(reader.get("defaultBitrate", "128"));
    }

    public String getDatabaseUrl() {
        return reader.get("databaseUrl");
    }

    public String getDatabaseUser() {
        return reader.get("databaseUser");
    }

    public String getDatabasePassword() {
        return reader.get("databasePassword", "");
    }

    public String getAdminLogin() {
        return reader.get("adminLogin");
    }

    public String getAdminPassword() {
        return reader.get("adminPassword");
    }
}