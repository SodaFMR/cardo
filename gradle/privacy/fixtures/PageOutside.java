package fixtures;
public class PageOutside {
    public static void go(android.content.Context context, String data) {
        new android.webkit.WebView(context).loadUrl("https://" + data + ".example.org/");
    }
}
