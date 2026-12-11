package radio.stats;

import radio.database.DatabaseHandler;
import radio.playlist.Track;

import java.sql.SQLException;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.logging.Logger;

public class StatisticsHandler {

    private static final Logger LOGGER = Logger.getLogger(StatisticsHandler.class.getName());

    private final DatabaseHandler database;
    private final ListenerRegistry registry;
    private final Map<Listener, Long> sessions = new ConcurrentHashMap<>();
    private final ExecutorService writer = Executors.newSingleThreadExecutor(task -> {
        Thread thread = new Thread(task, "stats-writer");
        thread.setDaemon(true);
        return thread;
    });

    public StatisticsHandler(DatabaseHandler database, ListenerRegistry registry) {
        this.database = database;
        this.registry = registry;
    }

    public void onListenerConnected(Listener listener) {
        writer.submit(() -> {
            try {
                long sessionId = database.startSession(listener.getAddress(), listener.getBitrate());
                sessions.put(listener, sessionId);
            } catch (SQLException e) {
                LOGGER.warning("Не вдалося записати початок сеансу: " + e.getMessage());
            }
        });
    }

    public void onListenerDisconnected(Listener listener) {
        writer.submit(() -> {
            Long sessionId = sessions.remove(listener);
            if (sessionId == null) {
                return;
            }
            try {
                database.endSession(sessionId);
            } catch (SQLException e) {
                LOGGER.warning("Не вдалося записати завершення сеансу: " + e.getMessage());
            }
        });
    }

    public void onTrackStarted(Track track, int listenersCount) {
        if (listenersCount <= 0 || track.getId() == 0) {
            return;
        }
        writer.submit(() -> {
            try {
                database.recordPlay(track.getId(), listenersCount);
            } catch (SQLException e) {
                LOGGER.warning("Не вдалося записати відтворення треку: " + e.getMessage());
            }
        });
    }

    public Statistics getStatistics() {
        try {
            return database.loadStatistics(registry.count());
        } catch (SQLException e) {
            LOGGER.warning("Не вдалося отримати статистику: " + e.getMessage());
            Statistics empty = new Statistics();
            empty.setActiveListeners(registry.count());
            return empty;
        }
    }

    public void flush() {
        try {
            writer.submit(() -> { }).get(3, TimeUnit.SECONDS);
        } catch (Exception e) {
            LOGGER.warning("Не всі записи статистики встигли зберегтися");
        }
    }
}