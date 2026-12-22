package io.github.sodafmr.cardo.creations.box;
public class InterfaceInTheBox {
    public static void go(android.webkit.WebView view, Object everything) {
        view.addJavascriptInterface(everything, "cardo");
    }
}
