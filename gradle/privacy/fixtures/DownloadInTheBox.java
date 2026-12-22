package io.github.sodafmr.cardo.creations.box;
public class DownloadInTheBox {
    public static void go(android.webkit.WebView view, android.app.DownloadManager manager) {
        view.setDownloadListener((url, agent, disposition, type, length) -> manager.enqueue(new android.app.DownloadManager.Request(android.net.Uri.parse(url))));
    }
}
