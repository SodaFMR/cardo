package fixtures;
public class Media {
    public static void go(String data) throws Exception {
        android.media.MediaPlayer p = new android.media.MediaPlayer();
        p.setDataSource("https://example.org/" + data);
        p.prepareAsync();
    }
}
