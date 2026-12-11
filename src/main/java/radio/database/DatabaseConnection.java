package radio.database;

import radio.config.ConfigHandler;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;

public class DatabaseConnection {

    private final String url;
    private final String user;
    private final String password;

    public DatabaseConnection(ConfigHandler config) {
        this.url = config.getDatabaseUrl();
        this.user = config.getDatabaseUser();
        this.password = config.getDatabasePassword();
        DriverManager.setLoginTimeout(5);
    }

    public Connection getConnection() throws SQLException {
        return DriverManager.getConnection(url, user, password);
    }
}