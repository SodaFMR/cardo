package fixtures;
public class Multicast {
    public static void go(byte[] data) throws Exception {
        java.net.MulticastSocket s = new java.net.MulticastSocket();
        s.send(new java.net.DatagramPacket(data, data.length, java.net.InetAddress.getByName("203.0.113.9"), 53));
        s.close();
    }
}
