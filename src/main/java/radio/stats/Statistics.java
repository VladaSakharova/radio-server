package radio.stats;

import radio.http.Json;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

public class Statistics {

    public static class TrackStat {
        public final String artist;
        public final String title;
        public final int plays;
        public final int listeners;

        public TrackStat(String artist, String title, int plays, int listeners) {
            this.artist = artist;
            this.title = title;
            this.plays = plays;
            this.listeners = listeners;
        }
    }

    private int totalSessions;
    private int activeListeners;
    private long totalListeningSeconds;
    private final List<TrackStat> topTracks = new ArrayList<>();
    private final Map<Integer, Integer> sessionsByHour = new TreeMap<>();
    private final Map<Integer, Integer> sessionsByBitrate = new TreeMap<>();

    public int getTotalSessions() {
        return totalSessions;
    }

    public void setTotalSessions(int totalSessions) {
        this.totalSessions = totalSessions;
    }

    public int getActiveListeners() {
        return activeListeners;
    }

    public void setActiveListeners(int activeListeners) {
        this.activeListeners = activeListeners;
    }

    public long getTotalListeningSeconds() {
        return totalListeningSeconds;
    }

    public void setTotalListeningSeconds(long totalListeningSeconds) {
        this.totalListeningSeconds = totalListeningSeconds;
    }

    public List<TrackStat> getTopTracks() {
        return topTracks;
    }

    public Map<Integer, Integer> getSessionsByHour() {
        return sessionsByHour;
    }

    public Map<Integer, Integer> getSessionsByBitrate() {
        return sessionsByBitrate;
    }

    public String toJson() {
        StringBuilder json = new StringBuilder("{");
        json.append("\"totalSessions\":").append(totalSessions);
        json.append(",\"activeListeners\":").append(activeListeners);
        json.append(",\"totalListeningSeconds\":").append(totalListeningSeconds);

        json.append(",\"topTracks\":[");
        for (int i = 0; i < topTracks.size(); i++) {
            TrackStat stat = topTracks.get(i);
            if (i > 0) {
                json.append(',');
            }
            json.append("{\"artist\":").append(Json.quote(stat.artist))
                    .append(",\"title\":").append(Json.quote(stat.title))
                    .append(",\"plays\":").append(stat.plays)
                    .append(",\"listeners\":").append(stat.listeners).append('}');
        }
        json.append(']');

        json.append(",\"sessionsByHour\":").append(mapToJson(sessionsByHour));
        json.append(",\"sessionsByBitrate\":").append(mapToJson(sessionsByBitrate));
        return json.append('}').toString();
    }

    private String mapToJson(Map<Integer, Integer> map) {
        StringBuilder json = new StringBuilder("{");
        boolean first = true;
        for (Map.Entry<Integer, Integer> entry : map.entrySet()) {
            if (!first) {
                json.append(',');
            }
            json.append('"').append(entry.getKey()).append("\":").append(entry.getValue());
            first = false;
        }
        return json.append('}').toString();
    }
}