package fixtures;
public class Dns {
    public static void go(String data) throws Exception {
        java.net.InetAddress.getByName(data + ".example.org");
    }
}
