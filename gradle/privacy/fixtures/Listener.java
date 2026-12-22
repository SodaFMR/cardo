package fixtures;
public class Listener {
    /** Only what the sign-in may do, and in a class that is not the one that may do it. */
    public static int go() throws Exception {
        java.net.InetAddress here = java.net.InetAddress.getByAddress(new byte[] {127, 0, 0, 1});
        try (java.net.ServerSocket s = new java.net.ServerSocket(0, 1, here); java.net.Socket c = s.accept()) {
            return c.getInputStream().read();
        }
    }
}
