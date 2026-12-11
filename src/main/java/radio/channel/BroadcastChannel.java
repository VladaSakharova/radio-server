package radio.channel;

import radio.playlist.Playlist;
import radio.playlist.PlaylistIterator;
import radio.playlist.Track;
import radio.stats.Listener;
import radio.stats.ListenerRegistry;
import radio.stats.StatisticsHandler;

import java.io.BufferedInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.NoSuchElementException;
import java.util.concurrent.TimeUnit;
import java.util.logging.Level;
import java.util.logging.Logger;


public class BroadcastChannel {

    private static final Logger LOGGER = Logger.getLogger(BroadcastChannel.class.getName());

    private final int bitrate;
    private final Path folder;
    private final ListenerRegistry registry;
    private final StatisticsHandler statistics;
    private final PlaylistIterator iterator;
    private final long bytesPerSecond;
    private final int chunkSize;

    private volatile boolean running;
    private volatile boolean skipRequested;
    private volatile Track currentTrack;
    private Thread thread;

    public BroadcastChannel(int bitrate, Path folder, Playlist playlist,
                            ListenerRegistry registry, StatisticsHandler statistics) {
        this.bitrate = bitrate;
        this.folder = folder;
        this.registry = registry;
        this.statistics = statistics;
        this.bytesPerSecond = bitrate * 1000L / 8;
        this.chunkSize = (int) Math.max(512, bytesPerSecond / 8);
        this.iterator = playlist.createIterator(
                track -> Files.isRegularFile(folder.resolve(track.getFileName())));
    }

    public void start() {
        running = true;
        thread = new Thread(this::run, "channel-" + bitrate);
        thread.setDaemon(true);
        thread.start();
        LOGGER.info("Канал " + bitrate + " kb/s запущено");
    }

    public void stop() {
        running = false;
        if (thread != null) {
            thread.interrupt();
        }
    }

    public void skip() {
        skipRequested = true;
    }

    public Track getCurrentTrack() {
        return currentTrack;
    }

    public int getBitrate() {
        return bitrate;
    }

    private void run() {
        while (running) {
            Track track = nextTrack();
            if (track == null) {
                LOGGER.warning("Канал " + bitrate + " kb/s: немає доступних треків у " + folder);
                if (!pause(TimeUnit.SECONDS.toNanos(3))) {
                    break;
                }
                continue;
            }
            currentTrack = track;
            int listeners = registry.getByBitrate(bitrate).size();
            Level level = listeners == 0 ? Level.FINE : Level.INFO;
            LOGGER.log(level, "Канал " + bitrate + " kb/s: зараз грає " + track);
            statistics.onTrackStarted(track, listeners);
            playTrack(track);
        }
    }

    private Track nextTrack() {
        try {
            return iterator.hasNext() ? iterator.next() : null;
        } catch (NoSuchElementException e) {
            return null;
        }
    }

    private void playTrack(Track track) {
        skipRequested = false;
        Path file = folder.resolve(track.getFileName());
        try (InputStream in = new BufferedInputStream(Files.newInputStream(file))) {
            byte[] buffer = new byte[chunkSize];
            long startNanos = System.nanoTime();
            long sentBytes = 0;
            int read;
            while (running && !skipRequested && (read = in.read(buffer)) != -1) {
                broadcast(buffer, read);
                sentBytes += read;
                long wait = startNanos + sentBytes * 1_000_000_000L / bytesPerSecond - System.nanoTime();
                if (wait > 0 && !pause(wait)) {
                    return;
                }
            }
        } catch (IOException e) {
            LOGGER.warning("Помилка читання файлу " + file + ": " + e.getMessage());
            pause(TimeUnit.MILLISECONDS.toNanos(500));
        }
    }

    private void broadcast(byte[] data, int length) {
        for (Listener listener : registry.getByBitrate(bitrate)) {
            try {
                listener.write(data, length);
            } catch (IOException e) {
                if (registry.remove(listener)) {
                    listener.close();
                    statistics.onListenerDisconnected(listener);
                    LOGGER.info("Слухача відключено: " + listener.getAddress() + " ("
                            + bitrate + " kb/s), активних: " + registry.count());
                }
            }
        }
    }

    private boolean pause(long nanos) {
        try {
            TimeUnit.NANOSECONDS.sleep(nanos);
            return true;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            running = false;
            return false;
        }
    }
}
