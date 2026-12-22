package fixtures;
public class StdlibRead {
    public static byte[] go(String data) throws Exception {
        return kotlin.io.TextStreamsKt.readBytes(new java.net.URL("https://example.org/" + data));
    }
}
