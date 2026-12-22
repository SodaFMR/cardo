# Privacy

Cardo has no account, no analytics, no crash reports and no ads. There is no server of ours. This page lists everything that can leave the phone, and what stays on it.

## What never leaves the phone

Your voice, what Cardo heard, your contacts, messages, call history, calendar, notes, reminders and settings. Listening, understanding and speaking all run on the phone. The microphone's audio sits in a short memory buffer that is overwritten and never saved.

If you teach Cardo your voice, it keeps a set of numbers calculated from it, encrypted with a key that stays in the phone. It does not keep the recordings. You can delete it in Settings.

## The three modes

You choose the mode during setup and can change it in Settings.

| Mode | What goes out |
| --- | --- |
| Offline | Nothing |
| Online answers | The requests in the next table, only when you ask a question that needs one |
| Your AI | Also what you ask, sent to the AI service you connected with your own account. Cardo says so before you connect it |

Cardo Offline is a separate app that only has the first mode. It does not ask Android for internet permission, so the system blocks any connection.

## What each online answer sends

| You ask about | Service | What it receives |
| --- | --- | --- |
| The weather | Open-Meteo (`geocoding-api.open-meteo.com`, `api.open-meteo.com`) | The name of the place and the language, then the coordinates of that city |
| A fact | Wikipedia (`en.wikipedia.org` or `es.wikipedia.org`) and Wikidata (`www.wikidata.org`) | The topic, or an item number |
| Exchange rates | European Central Bank (`www.ecb.europa.eu`) | Nothing. Everyone downloads the same daily file |

As with any connection, the service also sees your IP address. The request says that it comes from Cardo and which version. There are no cookies and nothing that identifies you or ties one request to the next. All of it is encrypted, and the app can only connect to the addresses above.

## What Cardo hands to other apps

When you ask for it, Cardo opens another app with what you said: a web search in your browser, a route in your maps app, a draft in your mail app or a chat in your messaging app. From there that app's own policy applies.

## Creations

A creation is a small app that opens inside Cardo, such as a shopping list or a habit month. Cardo treats every one as if a stranger had written it, including the five samples it comes with and any file you add.

- A creation runs in a process of its own that has no way to the internet. Android's kernel refuses that process any network connection. On top of that, Cardo answers every request the page makes and tells the engine that shows it to load nothing from outside.
- It cannot read your files, your contacts, your location or another creation, and it cannot use the camera or the microphone.
- It can keep up to 256 KB of its own data, which stays in Cardo's private storage. It is deleted with the creation.
- It can make the phone vibrate while you are looking at it, once you have touched it. It can also ask to share a text right after a tap of yours, and Android then asks you where to send it.
- When you leave it, its clock stops, and a minute later Cardo closes it. It opens again when you come back.
- Android's web engine shows the page. Cardo turns off its Safe Browsing and its usage figures, so it does not send addresses or statistics to its maker.

A creation only leaves the phone if you share it or save it to a file. That file has the page in it, and not what you wrote while using it. A file that you add from outside goes through the same checks, and Cardo warns you before it adds it.

Cardo Offline has no creations and no web engine code.

## Backups

Nothing of Cardo goes into Android's cloud backup or into the copy to a new phone. Your notes and reminders stay on the phone where you made them.

## Permissions

The exact list of each app is in [`gradle/privacy/`](gradle/privacy), and the build fails if an APK asks for anything else. Cardo asks for each one when you first need it, and works without the ones you refuse.

Two of them need a word:

- **Bluetooth** is only for the voice button of a car. When you press it, Cardo uses the microphone and speakers of the car until the answer ends. It does not look for devices around you and does not keep which car it was.
- **Notification access** lets Cardo read you your messages when you ask. It takes them from the notifications of messaging apps, and from any other app only if you turn it on in Settings. They stay in memory for up to 24 hours and are never written to storage. Clearing Cardo's data in Settings removes them at once.
