package radio.playlist;

import java.util.List;
import java.util.function.Predicate;

public class Playlist {

    private volatile List<Track> tracks = List.of();
    private volatile int version = 0;

    public synchronized void replaceAll(List<Track> newTracks) {
        tracks = List.copyOf(newTracks);
        version++;
    }

    public int size() {
        return tracks.size();
    }

    public List<Track> getTracks() {
        return tracks;
    }

    public int getVersion() {
        return version;
    }

    public PlaylistIterator createIterator() {
        return createIterator(track -> true);
    }

    public PlaylistIterator createIterator(Predicate<Track> availability) {
        return new PlaylistIterator(this, availability);
    }
}