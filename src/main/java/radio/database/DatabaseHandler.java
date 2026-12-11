package radio.database;

import radio.playlist.Track;
import radio.stats.Statistics;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.logging.Logger;

public class DatabaseHandler {

    private static final Logger LOGGER = Logger.getLogger(DatabaseHandler.class.getName());

    private static final String TOP_TRACKS_SQL = """
            SELECT t.artist, t.title, COUNT(p.id) AS plays, COALESCE(SUM(p.listeners_count), 0) AS listeners
            FROM track_plays p
            JOIN tracks t ON t.id = p.track_id
            GROUP BY t.id, t.artist, t.title
            ORDER BY listeners DESC, plays DESC
            LIMIT 5
            """;

    private final DatabaseConnection connection;

    public DatabaseHandler(DatabaseConnection connection) {
        this.connection = connection;
    }

    public void createTables() throws SQLException {
        String[] statements = {
                """
                CREATE TABLE IF NOT EXISTS tracks (
                    id SERIAL PRIMARY KEY,
                    title VARCHAR(255) NOT NULL,
                    artist VARCHAR(255) NOT NULL,
                    duration_sec INTEGER NOT NULL,
                    file_name VARCHAR(255) NOT NULL UNIQUE,
                    added_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP
                )
                """,
                """
                CREATE TABLE IF NOT EXISTS playlists (
                    id SERIAL PRIMARY KEY,
                    name VARCHAR(100) NOT NULL UNIQUE,
                    created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP
                )
                """,
                "ALTER TABLE playlists ADD COLUMN IF NOT EXISTS is_active BOOLEAN NOT NULL DEFAULT FALSE",
                """
                CREATE TABLE IF NOT EXISTS playlist_tracks (
                    id SERIAL PRIMARY KEY,
                    playlist_id INTEGER NOT NULL REFERENCES playlists(id) ON DELETE CASCADE,
                    track_id INTEGER NOT NULL REFERENCES tracks(id) ON DELETE CASCADE,
                    position INTEGER NOT NULL
                )
                """,
                """
                CREATE TABLE IF NOT EXISTS listening_sessions (
                    id SERIAL PRIMARY KEY,
                    listener_address VARCHAR(45) NOT NULL,
                    bitrate INTEGER NOT NULL,
                    connected_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
                    disconnected_at TIMESTAMP
                )
                """,
                """
                CREATE TABLE IF NOT EXISTS track_plays (
                    id SERIAL PRIMARY KEY,
                    track_id INTEGER NOT NULL REFERENCES tracks(id) ON DELETE CASCADE,
                    started_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
                    listeners_count INTEGER NOT NULL DEFAULT 0
                )
                """,
                "CREATE INDEX IF NOT EXISTS idx_sessions_connected ON listening_sessions (connected_at)",
                "CREATE INDEX IF NOT EXISTS idx_plays_started ON track_plays (started_at)"
        };

        try (Connection conn = connection.getConnection(); Statement statement = conn.createStatement()) {
            for (String sql : statements) {
                statement.execute(sql);
            }
        }
        LOGGER.info("Таблиці бази даних готові");
    }

    public int saveTrack(Track track) throws SQLException {
        String sql = """
                INSERT INTO tracks (title, artist, duration_sec, file_name)
                VALUES (?, ?, ?, ?)
                ON CONFLICT (file_name) DO UPDATE
                SET title = EXCLUDED.title, artist = EXCLUDED.artist, duration_sec = EXCLUDED.duration_sec
                RETURNING id
                """;
        try (Connection conn = connection.getConnection();
             PreparedStatement statement = conn.prepareStatement(sql)) {
            statement.setString(1, track.getTitle());
            statement.setString(2, track.getArtist());
            statement.setInt(3, track.getDurationSec());
            statement.setString(4, track.getFileName());
            try (ResultSet result = statement.executeQuery()) {
                result.next();
                return result.getInt(1);
            }
        }
    }

    public long startSession(String address, int bitrate) throws SQLException {
        String sql = "INSERT INTO listening_sessions (listener_address, bitrate) VALUES (?, ?) RETURNING id";
        try (Connection conn = connection.getConnection();
             PreparedStatement statement = conn.prepareStatement(sql)) {
            statement.setString(1, address);
            statement.setInt(2, bitrate);
            try (ResultSet result = statement.executeQuery()) {
                result.next();
                return result.getLong(1);
            }
        }
    }

    public void endSession(long sessionId) throws SQLException {
        String sql = "UPDATE listening_sessions SET disconnected_at = CURRENT_TIMESTAMP "
                + "WHERE id = ? AND disconnected_at IS NULL";
        try (Connection conn = connection.getConnection();
             PreparedStatement statement = conn.prepareStatement(sql)) {
            statement.setLong(1, sessionId);
            statement.executeUpdate();
        }
    }

    /** Сеанси, що лишилися відкритими після аварійної зупинки сервера. */
    public int closeUnfinishedSessions() throws SQLException {
        String sql = "UPDATE listening_sessions SET disconnected_at = connected_at WHERE disconnected_at IS NULL";
        try (Connection conn = connection.getConnection(); Statement statement = conn.createStatement()) {
            return statement.executeUpdate(sql);
        }
    }

    public void recordPlay(int trackId, int listenersCount) throws SQLException {
        String sql = "INSERT INTO track_plays (track_id, listeners_count) VALUES (?, ?)";
        try (Connection conn = connection.getConnection();
             PreparedStatement statement = conn.prepareStatement(sql)) {
            statement.setInt(1, trackId);
            statement.setInt(2, listenersCount);
            statement.executeUpdate();
        }
    }

    public Statistics loadStatistics(int activeListeners) throws SQLException {
        Statistics stats = new Statistics();
        stats.setActiveListeners(activeListeners);

        try (Connection conn = connection.getConnection(); Statement statement = conn.createStatement()) {
            try (ResultSet result = statement.executeQuery("""
                    SELECT COUNT(*),
                           COALESCE(SUM(EXTRACT(EPOCH FROM
                               (COALESCE(disconnected_at, CURRENT_TIMESTAMP) - connected_at))), 0)
                    FROM listening_sessions
                    """)) {
                if (result.next()) {
                    stats.setTotalSessions(result.getInt(1));
                    stats.setTotalListeningSeconds((long) result.getDouble(2));
                }
            }

            try (ResultSet result = statement.executeQuery(TOP_TRACKS_SQL)) {
                while (result.next()) {
                    stats.getTopTracks().add(new Statistics.TrackStat(
                            result.getString(1), result.getString(2), result.getInt(3), result.getInt(4)));
                }
            }

            try (ResultSet result = statement.executeQuery("""
                    SELECT EXTRACT(HOUR FROM connected_at)::int AS hour, COUNT(*)
                    FROM listening_sessions GROUP BY hour ORDER BY hour
                    """)) {
                while (result.next()) {
                    stats.getSessionsByHour().put(result.getInt(1), result.getInt(2));
                }
            }

            try (ResultSet result = statement.executeQuery("""
                    SELECT bitrate, COUNT(*) FROM listening_sessions GROUP BY bitrate ORDER BY bitrate
                    """)) {
                while (result.next()) {
                    stats.getSessionsByBitrate().put(result.getInt(1), result.getInt(2));
                }
            }
        }
        return stats;
    }

    /** Усі плейлисти: назва → впорядкований перелік ідентифікаторів треків. */
    public Map<String, List<Integer>> loadPlaylists() throws SQLException {
        String sql = """
                SELECT p.name, pt.track_id
                FROM playlists p
                LEFT JOIN playlist_tracks pt ON pt.playlist_id = p.id
                ORDER BY p.id, pt.position
                """;
        Map<String, List<Integer>> result = new LinkedHashMap<>();
        try (Connection conn = connection.getConnection();
             Statement statement = conn.createStatement();
             ResultSet rows = statement.executeQuery(sql)) {
            while (rows.next()) {
                List<Integer> ids = result.computeIfAbsent(rows.getString(1), key -> new ArrayList<>());
                int trackId = rows.getInt(2);
                if (!rows.wasNull()) {
                    ids.add(trackId);
                }
            }
        }
        return result;
    }

    public String loadActivePlaylistName() throws SQLException {
        String sql = "SELECT name FROM playlists WHERE is_active = TRUE ORDER BY id LIMIT 1";
        try (Connection conn = connection.getConnection();
             Statement statement = conn.createStatement();
             ResultSet result = statement.executeQuery(sql)) {
            return result.next() ? result.getString(1) : null;
        }
    }

    public void setActivePlaylist(String name) throws SQLException {
        String sql = "UPDATE playlists SET is_active = (name = ?)";
        try (Connection conn = connection.getConnection();
             PreparedStatement statement = conn.prepareStatement(sql)) {
            statement.setString(1, name);
            statement.executeUpdate();
        }
    }

    public void deletePlaylist(String name) throws SQLException {
        try (Connection conn = connection.getConnection();
             PreparedStatement statement = conn.prepareStatement("DELETE FROM playlists WHERE name = ?")) {
            statement.setString(1, name);
            statement.executeUpdate();
        }
    }

    public void savePlaylist(String name, List<Integer> trackIds) throws SQLException {
        try (Connection conn = connection.getConnection()) {
            conn.setAutoCommit(false);
            try {
                int playlistId;
                try (PreparedStatement statement = conn.prepareStatement("""
                        INSERT INTO playlists (name) VALUES (?)
                        ON CONFLICT (name) DO UPDATE SET name = EXCLUDED.name
                        RETURNING id
                        """)) {
                    statement.setString(1, name);
                    try (ResultSet result = statement.executeQuery()) {
                        result.next();
                        playlistId = result.getInt(1);
                    }
                }

                try (PreparedStatement statement = conn.prepareStatement(
                        "DELETE FROM playlist_tracks WHERE playlist_id = ?")) {
                    statement.setInt(1, playlistId);
                    statement.executeUpdate();
                }

                try (PreparedStatement statement = conn.prepareStatement(
                        "INSERT INTO playlist_tracks (playlist_id, track_id, position) VALUES (?, ?, ?)")) {
                    int position = 1;
                    for (int trackId : trackIds) {
                        statement.setInt(1, playlistId);
                        statement.setInt(2, trackId);
                        statement.setInt(3, position++);
                        statement.addBatch();
                    }
                    statement.executeBatch();
                }
                conn.commit();
            } catch (SQLException e) {
                conn.rollback();
                throw e;
            }
        }
    }
}