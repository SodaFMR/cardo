package fixtures;
public class Direct {
    public static void go(String data) throws Exception {
        java.net.Socket s = new java.net.Socket("203.0.113.9", 443);
        s.getOutputStream().write(data.getBytes());
    }
}
