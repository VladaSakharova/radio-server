package radio.facade;

import radio.channel.BroadcastChannel;
import radio.config.ConfigHandler;
import radio.database.DatabaseConnection;
import radio.database.DatabaseHandler;
import radio.library.LibraryScanner;
import radio.playlist.Playlist;
import radio.playlist.Track;
import radio.stats.Listener;
import radio.stats.ListenerRegistry;
import radio.stats.Statistics;
import radio.stats.StatisticsHandler;

import java.io.IOException;
import java.net.Socket;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentSkipListMap;
import java.util.logging.Logger;

public class RadioStationFacade {

    private static final Logger LOGGER = Logger.getLogger(RadioStationFacade.class.getName());
    private static final String DEFAULT_PLAYLIST = "Основний";

    private final ConfigHandler config;
    private final DatabaseHandler database;
    private final LibraryScanner scanner;
    private final Playlist playlist = new Playlist();
    private final ListenerRegistry registry = new ListenerRegistry();
    private final StatisticsHandler statistics;
    private final Map<Integer, BroadcastChannel> channels = new ConcurrentSkipListMap<>();

    private final Map<String, List<Track>> playlists = new LinkedHashMap<>();
    private String activePlaylist;
    private volatile List<Track> library = List.of();
    private volatile boolean databaseReady;
    private volatile boolean broadcasting;

    public RadioStationFacade(ConfigHandler config) {
        this.config = config;
        this.database = new DatabaseHandler(new DatabaseConnection(config));
        this.statistics = new StatisticsHandler(database, registry);
        this.scanner = new LibraryScanner(config, database);
    }

    public synchronized void startBroadcast() {
        if (broadcasting) {
            return;
        }
        databaseReady = prepareDatabase();

        library = scanner.scan(databaseReady);
        loadPlaylists();
        List<Track> active = activePlaylist == null ? List.of() : playlists.get(activePlaylist);
        playlist.replaceAll(active);
        if (playlist.size() == 0) {
            LOGGER.warning("У бібліотеці немає треків, перевірте папку " + config.getMusicFolder());
        }

        for (int bitrate : config.getBitrates()) {
            Path folder = Paths.get(config.getMusicFolder(), String.valueOf(bitrate));
            if (!Files.isDirectory(folder)) {
                LOGGER.warning("Канал " + bitrate + " kb/s вимкнено: немає папки " + folder);
                continue;
            }
            BroadcastChannel channel = new BroadcastChannel(bitrate, folder, playlist, registry, statistics);
            channels.put(bitrate, channel);
            channel.start();
        }
        broadcasting = true;
        LOGGER.info("Мовлення розпочато, активні канали: " + channels.keySet());
    }

    public synchronized void stopBroadcast() {
        broadcasting = false;
        channels.values().forEach(BroadcastChannel::stop);
        channels.clear();
        for (Listener listener : registry.getAll()) {
            statistics.onListenerDisconnected(listener);
        }
        registry.closeAll();
        statistics.flush();
        LOGGER.info("Мовлення зупинено");
    }

    public void handleNewConnection(Socket socket, int bitrate) throws IOException {
        Listener listener = new Listener(socket, bitrate);
        registry.add(listener);
        statistics.onListenerConnected(listener);
        LOGGER.info("Новий слухач: " + listener.getAddress() + " (" + bitrate
                + " kb/s), активних: " + registry.count());
    }

    public void skipTrack() {
        channels.values().forEach(BroadcastChannel::skip);
    }

    // ---- Керування плейлистами ----

    /** Створює новий плейлист або оновлює наявний (треки в заданому порядку). */
    public synchronized void savePlaylist(String name, List<String> fileNames) {
        String cleanName = name == null ? "" : name.trim();
        if (cleanName.isEmpty() || cleanName.length() > 100) {
            throw new IllegalArgumentException("Некоректна назва плейлиста");
        }

        Map<String, Track> byFile = new HashMap<>();
        for (Track track : library) {
            byFile.put(track.getFileName(), track);
        }
        List<Track> selected = new ArrayList<>();
        for (String fileName : fileNames) {
            Track track = byFile.get(fileName);
            if (track != null && !selected.contains(track)) {
                selected.add(track);
            }
        }
        if (selected.isEmpty()) {
            throw new IllegalArgumentException("Плейлист не може бути порожнім");
        }

        playlists.put(cleanName, selected);
        persistPlaylist(cleanName, selected);
        if (cleanName.equals(activePlaylist)) {
            playlist.replaceAll(selected);
        }
        LOGGER.info("Плейлист «" + cleanName + "» збережено, треків: " + selected.size());
    }


    public synchronized void activatePlaylist(String name) {
        List<Track> tracks = playlists.get(name);
        if (tracks == null) {
            throw new IllegalArgumentException("Плейлист не знайдено");
        }
        activePlaylist = name;
        playlist.replaceAll(tracks);
        persistActive(name);
        skipTrack();
        LOGGER.info("Активний плейлист: «" + name + "»");
    }

    public synchronized void deletePlaylist(String name) {
        if (!playlists.containsKey(name)) {
            throw new IllegalArgumentException("Плейлист не знайдено");
        }
        if (name.equals(activePlaylist)) {
            throw new IllegalStateException("Активний плейлист видалити не можна");
        }
        playlists.remove(name);
        if (databaseReady) {
            try {
                database.deletePlaylist(name);
            } catch (SQLException e) {
                LOGGER.warning("Не вдалося видалити плейлист із бази даних: " + e.getMessage());
            }
        }
        LOGGER.info("Плейлист «" + name + "» видалено");
    }

    public synchronized Map<String, List<Track>> getPlaylists() {
        return new LinkedHashMap<>(playlists);
    }

    public synchronized String getActivePlaylistName() {
        return activePlaylist;
    }

    public synchronized int rescanLibrary() {
        List<Track> scanned = scanner.scan(databaseReady);
        library = scanned;
        LOGGER.info("Бібліотеку оновлено, треків: " + scanned.size());
        return scanned.size();
    }

    // ---- Стан станції ----

    public Statistics getStatistics() {
        return statistics.getStatistics();
    }

    public boolean supportsBitrate(int bitrate) {
        return channels.containsKey(bitrate);
    }

    public boolean isBroadcasting() {
        return broadcasting;
    }

    public int getDefaultBitrate() {
        return config.getDefaultBitrate();
    }

    public int getListenerCount() {
        return registry.count();
    }

    public List<Listener> getListeners() {
        return registry.getAll();
    }

    public List<Track> getLibrary() {
        return library;
    }

    public Track getCurrentTrack() {
        BroadcastChannel channel = channels.get(config.getDefaultBitrate());
        if (channel == null && !channels.isEmpty()) {
            channel = channels.values().iterator().next();
        }
        return channel == null ? null : channel.getCurrentTrack();
    }

    // ---- Внутрішні методи ----

    private void loadPlaylists() {
        playlists.clear();
        activePlaylist = null;

        Map<Integer, Track> byId = new HashMap<>();
        for (Track track : library) {
            if (track.getId() > 0) {
                byId.put(track.getId(), track);
            }
        }

        String savedActive = null;
        if (databaseReady) {
            try {
                for (Map.Entry<String, List<Integer>> entry : database.loadPlaylists().entrySet()) {
                    List<Track> tracks = new ArrayList<>();
                    for (int id : entry.getValue()) {
                        Track track = byId.get(id);
                        if (track != null) {
                            tracks.add(track);
                        }
                    }
                    if (!tracks.isEmpty()) {
                        playlists.put(entry.getKey(), tracks);
                    }
                }
                savedActive = database.loadActivePlaylistName();
            } catch (SQLException e) {
                LOGGER.warning("Не вдалося завантажити плейлисти: " + e.getMessage());
            }
        }

        if (playlists.isEmpty() && !library.isEmpty()) {
            playlists.put(DEFAULT_PLAYLIST, new ArrayList<>(library));
            persistPlaylist(DEFAULT_PLAYLIST, library);
        }

        if (savedActive != null && playlists.containsKey(savedActive)) {
            activePlaylist = savedActive;
        } else if (!playlists.isEmpty()) {
            activePlaylist = playlists.keySet().iterator().next();
            persistActive(activePlaylist);
        }
        LOGGER.info("Плейлистів: " + playlists.size() + ", активний: " + activePlaylist);
    }

    private void persistPlaylist(String name, List<Track> tracks) {
        if (!databaseReady) {
            return;
        }
        List<Integer> ids = tracks.stream().map(Track::getId).filter(id -> id > 0).toList();
        try {
            database.savePlaylist(name, ids);
        } catch (SQLException e) {
            LOGGER.warning("Не вдалося зберегти плейлист у базі даних: " + e.getMessage());
        }
    }

    private void persistActive(String name) {
        if (!databaseReady) {
            return;
        }
        try {
            database.setActivePlaylist(name);
        } catch (SQLException e) {
            LOGGER.warning("Не вдалося зберегти активний плейлист: " + e.getMessage());
        }
    }

    private boolean prepareDatabase() {
        try {
            database.createTables();
            int closed = database.closeUnfinishedSessions();
            if (closed > 0) {
                LOGGER.info("Закрито незавершених сеансів після попереднього запуску: " + closed);
            }
            return true;
        } catch (SQLException e) {
            LOGGER.severe("База даних недоступна, статистика вестись не буде: " + e.getMessage());
            return false;
        }
    }
}