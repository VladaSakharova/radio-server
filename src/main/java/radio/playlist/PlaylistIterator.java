package radio.playlist;

import java.util.Iterator;
import java.util.List;
import java.util.NoSuchElementException;
import java.util.function.Predicate;


public class PlaylistIterator implements Iterator<Track> {

    private final Playlist playlist;
    private final Predicate<Track> available;
    private int position = 0;
    private int knownVersion;

    public PlaylistIterator(Playlist playlist, Predicate<Track> available) {
        this.playlist = playlist;
        this.available = available;
        this.knownVersion = playlist.getVersion();
    }

    @Override
    public boolean hasNext() {
        return pick(false) != null;
    }

    @Override
    public Track next() {
        Track track = pick(true);
        if (track == null) {
            throw new NoSuchElementException("У плейлисті немає доступних треків");
        }
        return track;
    }

    private synchronized Track pick(boolean advance) {
        int version = playlist.getVersion();
        List<Track> snapshot = playlist.getTracks();
        if (version != knownVersion) {
            knownVersion = version;
            position = 0;
        }

        int size = snapshot.size();
        for (int i = 0; i < size; i++) {
            int index = (position + i) % size;
            Track candidate = snapshot.get(index);
            if (available.test(candidate)) {
                if (advance) {
                    position = (index + 1) % size;
                }
                return candidate;
            }
        }
        return null;
    }
}