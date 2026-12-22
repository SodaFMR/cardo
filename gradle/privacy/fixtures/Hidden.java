package fixtures;
public class Hidden {
    /** The name of the class is put together while it runs, so only the call that uses it can be seen. */
    public static Object go(byte[] name) throws Exception {
        return Class.forName(new String(name)).getDeclaredConstructor().newInstance();
    }
}
