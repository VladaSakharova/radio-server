package radio.library;

import radio.config.ConfigHandler;
import radio.database.DatabaseHandler;
import radio.playlist.Track;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.logging.Logger;
import java.util.stream.Stream;

public class LibraryScanner {

    private static final Logger LOGGER = Logger.getLogger(LibraryScanner.class.getName());

    private final ConfigHandler config;
    private final DatabaseHandler database;

    public LibraryScanner(ConfigHandler config, DatabaseHandler database) {
        this.config = config;
        this.database = database;
    }

    public List<Track> scan(boolean saveToDatabase) {
        Map<String, Track> tracks = new LinkedHashMap<>();

        for (int bitrate : config.getBitrates()) {
            Path folder = Paths.get(config.getMusicFolder(), String.valueOf(bitrate));
            if (!Files.isDirectory(folder)) {
                LOGGER.warning("Папку не знайдено: " + folder);
                continue;
            }
            try (Stream<Path> files = Files.list(folder)) {
                files.filter(path -> path.getFileName().toString().toLowerCase().endsWith(".mp3"))
                        .sorted()
                        .forEach(path -> tracks.computeIfAbsent(
                                path.getFileName().toString(),
                                name -> createTrack(path, name, bitrate, saveToDatabase)));
            } catch (IOException e) {
                LOGGER.warning("Не вдалося прочитати папку " + folder + ": " + e.getMessage());
            }
        }

        LOGGER.info("Знайдено треків: " + tracks.size());
        return new ArrayList<>(tracks.values());
    }

    private Track createTrack(Path path, String fileName, int bitrate, boolean saveToDatabase) {
        long size = 0;
        try {
            size = Files.size(path);
        } catch (IOException e) {
            LOGGER.warning("Не вдалося визначити розмір файлу " + path);
        }
        int durationSec = (int) (size * 8 / (bitrate * 1000L));

        String base = fileName.substring(0, fileName.length() - 4);
        String artist = "Невідомий виконавець";
        String title = base;
        int separator = base.indexOf(" - ");
        if (separator > 0) {
            artist = base.substring(0, separator).trim();
            title = base.substring(separator + 3).trim();
        }

        Track track = new Track(fileName, title, artist, durationSec);
        if (saveToDatabase) {
            try {
                track.setId(database.saveTrack(track));
            } catch (SQLException e) {
                LOGGER.warning("Не вдалося зберегти трек у базі даних: " + e.getMessage());
            }
        }
        return track;
    }
}