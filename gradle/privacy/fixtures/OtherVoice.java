package fixtures;
/** Hands a text to the voice of another app, from a class that is not the one for it. */
public class OtherVoice {
    static void run(android.content.Context context, String text) {
        new android.speech.tts.TextToSpeech(context, null).speak(text, 0, null, "");
    }
}
