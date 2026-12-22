package io.github.sodafmr.cardo.creations.box;
public class PageWithAnOriginInTheBox {
    public static void go(android.webkit.WebView view, String html) {
        view.loadDataWithBaseURL("https://example.org/", html, "text/html", "utf-8", null);
    }
}
