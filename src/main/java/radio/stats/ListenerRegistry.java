package radio.stats;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

public class ListenerRegistry {

    private final Set<Listener> listeners = ConcurrentHashMap.newKeySet();

    public void add(Listener listener) {
        listeners.add(listener);
    }

    public boolean remove(Listener listener) {
        return listeners.remove(listener);
    }

    public List<Listener> getAll() {
        return new ArrayList<>(listeners);
    }

    public List<Listener> getByBitrate(int bitrate) {
        List<Listener> result = new ArrayList<>();
        for (Listener listener : listeners) {
            if (listener.getBitrate() == bitrate) {
                result.add(listener);
            }
        }
        return result;
    }

    public int count() {
        return listeners.size();
    }

    public void closeAll() {
        for (Listener listener : listeners) {
            listener.close();
        }
        listeners.clear();
    }
}