package fixtures;
public class Async {
    public static void go(String data) throws Exception {
        java.nio.channels.AsynchronousSocketChannel ch = java.nio.channels.AsynchronousSocketChannel.open();
        ch.connect(new java.net.InetSocketAddress("203.0.113.9", 443)).get();
        ch.write(java.nio.ByteBuffer.wrap(data.getBytes())).get();
    }
}
