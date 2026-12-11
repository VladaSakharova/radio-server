package radio.playlist;

public class Track {

    private int id;
    private final String fileName;
    private final String title;
    private final String artist;
    private final int durationSec;

    public Track(String fileName, String title, String artist, int durationSec) {
        this.fileName = fileName;
        this.title = title;
        this.artist = artist;
        this.durationSec = durationSec;
    }

    public int getId() {
        return id;
    }

    public void setId(int id) {
        this.id = id;
    }

    public String getFileName() {
        return fileName;
    }

    public String getTitle() {
        return title;
    }

    public String getArtist() {
        return artist;
    }

    public int getDurationSec() {
        return durationSec;
    }

    @Override
    public String toString() {
        return artist + " — " + title;
    }
}