package io.github.sodafmr.cardo.creations.box;
/** What the box does, and the only class here that may pass: with the rules of the app that has creations, never with the others. */
public class AllowedPageInTheBox extends android.webkit.WebViewClient {
    @Override
    public android.webkit.WebResourceResponse shouldInterceptRequest(android.webkit.WebView view, android.webkit.WebResourceRequest request) {
        view.getSettings().setBlockNetworkLoads(true);
        return new android.webkit.WebResourceResponse("text/plain", "utf-8", null);
    }
}
