package fixtures;
public class Content {
    public static Object go(String data) throws Exception {
        return new java.net.URL("https://" + data + ".example.org/").getContent();
    }
}
