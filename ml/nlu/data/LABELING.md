# Cardo NLU labeling guide

This guide is binding for everyone who labels Cardo utterances. That includes the authors of the training
templates and value lists (`data/templates/`, `data/values/`) and the authors of the independent held-out
set (`data/heldout/`). Two people who follow it on the same sentence must produce the same intent and the
same slot spans, word for word. Slot exact-match on the held-out set should measure the model, not
disagreements between authors.

The catalog (63 intents, 35 slot types) comes from
`brain/src/main/kotlin/io/github/sodafmr/cardo/brain/schema/IntentCatalog.kt`. The table in §3 is read by
`cardo_nlu.templates.slot_policy()` and checked against that file, so keep its format.

Notation: `text` → intent · slot `span`. Spans are written as they appear after normalization.

---

## 1. Mechanics

1. **Normalize first.** All comparisons use `normalize()` (`cardo_nlu/normalize.py`, which mirrors the Kotlin
   `TextNormalizer`): NFKC, lowercase, curly apostrophes → `'`, `: . ,` kept only between two digits,
   letters/digits/spaces and `% + * / ' -` kept, everything else → space, whitespace collapsed (so `#` is dropped: `ring #2` → `ring 2`). A *word* is a
   space-separated token of the normalized text.
2. **Whole words, contiguous, exact.** A slot span is one or more consecutive whole words of the normalized
   sentence. It is never part of a word. `7:30pm`, `50%`, `wi-fi`, `ana's` and `5km` are each one word.
3. **First occurrence wins.** The held-out format locates a span by its first occurrence in the normalized
   text. Don't write a sentence where the intended span's first occurrence is somewhere else.
4. **No overlap, no nesting.** A word belongs to at most one span. A name inside a message body is part of the
   body, not a `contact`.
5. **Only the slots the intent allows (§3).** Words that look like another slot type are left unlabelled
   (tag `O`). For example, a time inside a message body, "mom" inside a reminder task, or "speaker" in a call.
6. **Required slots may be missing.** "set an alarm" is still `alarm.set`; the dialog asks for the time.
7. **One span per value.** A contiguous date+time is one `datetime` span. Use two spans of the same type only
   when other words separate them (§4 `datetime`).
8. Slot order in a held-out `slots` list is the order of appearance.

### Global span rules

These apply to every slot type unless its section in §4 says otherwise.

- **G1 Prepositions out.** Leading prepositions, the Spanish personal *a*, and the contractions *al* / *del*
  are outside the span: to, for, with, from, by, on, at, in, of, about, a, al, de, del, con, para, por, en,
  sobre. **Exceptions:** `datetime` and `recurrence` keep their temporal introducers (§4), and `expression`
  keeps a leading article.
- **G2 Determiners out (name and title slots only).** Leading articles, possessives and quantifiers (a, an,
  the, my, your, his, her, our, some, any, un, una, unos, unas, el, la, los, las, lo, mi, mis, tu, su, sus,
  nuestro, algo de, un poco de) are outside the span for `contact`, `app_name`, `messaging_app`,
  `email_subject`, `event_title`, `label`, `list_name`, `location`, `place`, `destination`, `language`,
  `search_query` and `media_query`. Keep the article when it is part of a proper name as normally written (The Beatles,
  The Office, La Paz, Los Ángeles, El Corte Inglés, La Casa de Papel). This holds for `location`, `destination` and `place` too: a Spanish place name conventionally written with a capital article keeps it (`el retiro`, `la habana`, `la alhambra`), while a common-noun article stays outside (`el gimnasio` → `gimnasio`). A contraction (al, del) puts the article outside as well (`voy al retiro` → `retiro`). Dictated slots (`message_body`,
  `note_text`, `task`) are verbatim and never lose words after their introducer.
- **G3 Edges are clean, the inside is untouched.** Fillers (um, uh, like, so, eh, este, pues, o sea, bueno,
  a ver), politeness (please, por favor, porfa, thanks, gracias), and a vocative "Cardo" are outside when they
  sit at a span's edge. Inside a span they stay, because spans are contiguous. Exception: a dictated slot made
  only of a politeness word (`tell mom thanks` → body `thanks`) keeps it.
- **G4 Possessive `'s`** stays attached: the span is the whole word (`call ana's mobile` → contact `ana's`,
  `what's apple's stock price` → search_query `apple's`).
- **G5 Self-corrections:** label only the final value. In `call ana no wait pedro` the contact is `pedro`.
- **G6 Wake word:** utterances start after the wake word, and the app strips a leading "Cardo / hey Cardo /
  oye Cardo". Do not write it at the start. Elsewhere it is an ordinary unlabelled word.

---

## 2. Language

- The user chooses English or Spanish, and the recogniser, the texts and the model input all use that language.
  Every sentence is written in one language: `templates/en` and `heldout/en.jsonl` in English, `templates/es`
  and `heldout/es.jsonl` in Spanish.
- Never mix the two in the grammar of a sentence (`cancel mi alarma`, `pause it por favor`).
- Foreign names of people, places, apps, songs and brands are fine in both languages (`play Despacito`,
  `abre Google Maps`). So are loanwords that Spanish speakers use (`dale al play`, `hazme un selfie`), and the
  words to translate in `translate.text` (`what does gracias mean in english`).

---

## 3. Intents and the slots they may carry

Required slots match `IntentCatalog.requiredSlots`. Optional slots are the only others allowed. `—` means
none. Any slot type not listed for an intent is never labelled in that intent.

| Intent | Required | Optional | Meaning |
|---|---|---|---|
| `call.contact` | `contact` | `number_label`, `messaging_app` | Phone call to a named person or relation, or a call to them in WhatsApp, Telegram or Signal |
| `call.number` | `phone_number` | — | Phone call to a spoken number |
| `call.last` | — | — | Redial the last outgoing call or call back the last incoming or missed one |
| `call.history` | — | `contact` | Show or read the call log: recent or missed calls, "who called me", "did Ana call" |
| `call.control` | — | — | Answer, reject or hang up the current call |
| `message.send` | `contact`, `message_body` | `phone_number`, `messaging_app` | New text message (SMS, WhatsApp, Telegram, Signal) to a named recipient or number |
| `message.read` | — | `contact`, `messaging_app` | Read out or check new messages and emails |
| `message.reply` | `message_body` | — | Reply to the message just read or the latest one, with no recipient named |
| `email.compose` | — | `contact`, `email_subject`, `message_body` | Start an email; it is handed off to the mail app |
| `alarm.set` | `datetime` | `recurrence`, `label` | Create an alarm at a clock time ("wake me up…") |
| `alarm.show` | — | — | Show the alarms that are set |
| `alarm.next` | — | — | Ask when the next alarm is or whether one is set |
| `alarm.control` | — | `datetime`, `label`, `new_datetime` | Turn on or off, delete, move, stop or snooze an existing alarm |
| `timer.set` | `duration` | `label` | Start a countdown timer |
| `timer.show` | — | `label`, `duration` | Show timers or the time left |
| `timer.control` | — | `label`, `duration` | Cancel, pause, resume, extend or change a running timer |
| `stopwatch.start` | — | — | Start or restart the stopwatch |
| `stopwatch.stop` | — | — | Stop, pause or reset the stopwatch |
| `reminder.create` | `task` | `datetime`, `recurrence`, `list_name`, `trigger` | Remind me to do something, at a time, on arriving or leaving somewhere, or with no time; add something to a list |
| `reminder.list` | — | `datetime`, `list_name` | List reminders, optionally for a day or range; show a list |
| `reminder.cancel` | — | `task`, `datetime`, `list_name` | Cancel, delete or mark done a reminder; take something off a list |
| `note.create` | `note_text` | — | Save a note in Cardo's notes |
| `note.show` | — | `search_query` | Open, read or search Cardo's notes |
| `calendar.create` | `event_title`, `datetime` | `duration`, `location` | Create a calendar event or appointment |
| `calendar.query` | — | `datetime`, `event_title` | What's on the calendar, the next event or meeting, or when a given event is |
| `calendar.control` | `event_title` | `datetime`, `new_datetime` | Move or delete an existing event |
| `contact.query` | `contact` | — | Phone number, email, address or birthday of a contact, or their card |
| `app.open` | `app_name` | — | Open an installed app by name, including Settings and Calendar |
| `camera.open` | — | `camera_mode` | Open the camera, take a photo or selfie, record a video |
| `device.flashlight` | — | `on_off` | Flashlight or torch on, off or toggle |
| `device.volume` | — | `level`, `volume_stream` | Volume up, down, set, mute, unmute or max, for media, ring, alarm or call |
| `device.ringer` | — | `ringer_mode` | Phone ringer to silent, vibrate or normal |
| `device.dnd` | — | `on_off`, `duration`, `datetime` | Do Not Disturb on or off, optionally for a while or until a time |
| `device.brightness` | — | `level` | Screen brightness up, down, set, max or min |
| `device.panel` | — | `setting`, `on_off` | Wi-Fi, Bluetooth, mobile data, airplane mode, dark mode, battery saver, location, NFC or hotspot (Cardo opens the panel) |
| `device.battery` | — | — | Battery level or charge |
| `media.control` | — | `media_action`, `duration` | Play, pause, resume, next, previous or stop on whatever is playing; move forward or back in it |
| `media.play` | — | `media_query`, `app_name` | Play specific content, or music in general, optionally in an app |
| `media.now` | — | — | What song is playing, who sings it |
| `info.time` | — | `place` | Current time, here or in a city or country |
| `info.date` | — | `datetime` | Today's date or day of the week, the weekday of a given date, or how long until a date |
| `info.briefing` | — | — | Summary of the day: weather, events, reminders |
| `calc.evaluate` | `expression` | — | Arithmetic: + − × ÷, percent, roots, powers |
| `convert.units` | `quantity`, `unit_from`, `unit_to` | — | Convert a quantity between units or currencies, or ask an exchange rate |
| `web.search` | `search_query` | — | Web search: asked for explicitly ("search / google / look up / busca …"), or a question that only a web page can answer (§5.11) |
| `knowledge.query` | `search_query` | — | A fact, description or live result about one public thing (§5.11) |
| `translate.text` | `search_query`, `language` | — | Translate words into a language, or ask how they are said in it |
| `weather.query` | — | `place`, `datetime` | Weather, temperature, rain or forecast |
| `maps.search` | `search_query` | — | Find a place or business on the map |
| `maps.directions` | `destination` | `travel_mode` | Directions or navigation to a destination |
| `maps.parking` | — | — | Remember where the car is parked, or find it |
| `cardo.help` | — | — | What can you do, help, how do I use you |
| `cardo.cancel` | — | — | Abort the current turn: cancel, never mind, forget it, stop, déjalo, olvídalo |
| `cardo.yes` | — | — | Affirmative answer: yes, sure, do it, sí, vale, dale |
| `cardo.no` | — | — | Negative answer: no, nope, better not, mejor no |
| `cardo.repeat` | — | — | Say that again, what?, repite, ¿cómo? |
| `cardo.settings` | — | — | Cardo's own settings: language, the owner's voice, the wake phrase, going online |
| `chitchat.greeting` | — | — | Hello, good morning, how are you, hola, buenas |
| `chitchat.thanks` | — | — | Thanks, thank you, gracias |
| `chitchat.identity` | — | — | Who or what are you, your name, who made you, are you a robot |
| `chitchat.joke` | — | — | Tell a joke, make me laugh |
| `chitchat.random` | — | — | Flip a coin, roll a die, pick a random number |
| `out_of_scope` | — | — | Everything else: no slots ever |

### Edges per intent

Only the non-obvious cases are listed here. §5 resolves conflicts between intents.

- **call.contact**: "call back Ana" and "return Ana's call" are `call.contact`, because a person is named.
  "On speaker" / "en altavoz" is not a slot. "Call Ana on WhatsApp" gives messaging_app `whatsapp`. A video call
  is `call.contact` too, with or without an app; "video" is not a slot.
- **call.number**: emergency or short numbers ("call 112") count. A sentence with both a name and a number
  is `call.number`, and only the number is labelled.
- **call.last**: "redial", "call the last number", "call back" with no name, "devuelve la llamada", "vuelve
  a llamar".
- **call.history**: "did Ana call me?" gives contact `ana`. "Did anyone from work call?" has no contact.
- **call.control**: about the call that is ringing or in progress: "answer the phone", "pick up", "decline it",
  "hang up", "send it to voicemail", "cuelga", "cógelo". A bare "answer", "contesta" or "responde" is
  `message.reply`; the dialog turns it into answering the call while the phone rings.
- **message.send**: "tell X …", "ask X …", "text / WhatsApp / escríbele a X …". "Reply to Ana saying …"
  names a recipient, so it is `message.send`. A recipient given as a number goes in `phone_number`, not
  `contact`.
- **message.read**: "any new messages?", "what did Ana say?", "léeme los wasaps de Pedro". Reading or checking
  email belongs here, with the word as messaging_app: "read my emails" → `emails`, "check my inbox" → `inbox`,
  "tengo correos nuevos" → `correos`.
- **message.reply**: "reply …", "respond …", "answer …", "contéstale / respóndele que …". The *le* clitic is
  not a name.
- **email.compose**: writing or sending an email, mail or correo. A spoken address ("ana at gmail dot com") is
  the `contact`.
- **alarm.set**: "wake me up …", "despiértame …". "Alarm in 20 minutes" stays `alarm.set` with datetime
  `in 20 minutes`.
- **alarm.show**: "show / list / check / edit my alarms", "how many alarms do I have". No change is named.
- **alarm.control**: changes an alarm that exists. "Cancel / delete / turn off / turn on / move / change my
  alarm", "stop the alarm", "snooze", "five more minutes", "let me sleep a bit longer". What identifies the alarm is `datetime`
  ("my 7 am alarm", "tomorrow's alarm", "the morning alarm") or `label` ("the gym alarm", "the weekday alarm").
  How long to snooze is not a slot. An amount to shift by is `new_datetime` ("an hour later").
- **alarm.next**: a time that only identifies the alarm ("is my 7 am alarm on?", "¿está puesta la alarma de
  las 7?") is not a slot; the intent carries none.
- **timer.show**: "how long is left on the pasta timer" gives label `pasta`; "… on the 10 minute timer" gives
  duration `10 minute`.
- **timer.control**: the same two slots identify the timer. When time is added or the timer is set to another length, `duration` is that amount:
  "add 5 minutes to the pasta timer" → duration `5 minutes`, label `pasta`. "More", "another", "más" and "otro"
  next to the amount are outside ("two more minutes" → `two more minutes`, because the span is contiguous; "5
  minutos más" → `5 minutos`; "otros 5 minutos" → `5 minutos`; "another minute" → `minute`).
  A remark next to the command names nothing: "the pasta's ready, stop the timer" and "hoy libro, quita la alarma"
  carry no label and no datetime.
- **stopwatch.***: needs the word stopwatch or cronómetro (or "start timing" / "empieza a cronometrar"). In
  Spanish, *cronómetro* is the stopwatch; *temporizador* is the timer.
  Resuming the stopwatch (resume, continue, unpause, reanuda, continúa el cronómetro) is `stopwatch.start`.
- **reminder.create**: a condition ("when I get home", "en cuanto salga del trabajo") is the `trigger`. "Add milk
  to the shopping list" gives task `milk`, list_name `shopping`. "My list" and "the list" name no list.
- **reminder.list**: "what's on my shopping list" gives list_name `shopping`. "My reminder list" / "la lista de
  recordatorios" is all of them, with no slot.
- **reminder.cancel**: "cancel the reminder to call mom" gives task `call mom`. "Borra el recordatorio de
  las 5" gives datetime `las 5`. "Take milk off the shopping list" gives task `milk`, list_name `shopping`.
  "I've bought the milk" / "ya he comprado la leche" marks it done: task `milk` / `leche`.
- **note.show**: "open / show / read my notes" refers to Cardo's notes. A named notes app ("open Keep") is
  `app.open`. "Find my note about the wifi" gives search_query `wifi`.
- **calendar.query**: "when's my next meeting" has no slot ("next" is a keyword, not a datetime). A given event is
  the `event_title`: "when is my dentist appointment" → `dentist`.
  "Show / see / check my calendar" and "ver / mira / consulta el calendario o la agenda" are `calendar.query`;
  "open the calendar" with an open verb stays `app.open` (§5.12).
- **calendar.control**: "cancel my dentist appointment", "move the meeting with Ana to Friday", "quita la cena del
  calendario". What identifies the event is `event_title` or `datetime`; the time to move it to is `new_datetime`.
- **contact.query**: "what's Ana's number", "where does my brother live", "when is mum's birthday", "enséñame el
  contacto de Luis". The field asked for (number, email, address, birthday) is not a slot. The birthday of a well-known public
  figure is `knowledge.query`.
- **app.open**: "open settings / ajustes" gives app_name `settings`. A settings screen that is not one of
  the panels ("open sound settings") is also `app.open`, with app_name `sound settings`. "Open the camera"
  is `camera.open`, and "open Wi-Fi settings" is `device.panel`.
- **device.flashlight**: flashlight, torch, linterna, "the light", "lights" (on its own), luz.
  A bare feminine clitic command with no object ("apágala", "enciéndela") is `device.flashlight`, on_off = the verb.
- **device.volume**: louder, quieter, más alto, bájale, mute or unmute the sound or music, volume to N.
- **device.ringer**: silent, vibrate or normal mode, and "mute / silence the phone or ringer".
- **device.brightness**: auto-brightness and screen rotation are `out_of_scope` (no panel exists for them).
- **device.panel**: only the nine settings listed. "Turn on Wi-Fi" counts even though Cardo only opens the
  panel.
- **media.play**: "play Spotify" gives app_name `spotify` with no query. "Play music" / "pon música" carries
  no slot.
- **media.control**: "skip 30 seconds" gives media_action `skip`, duration `30 seconds`; "rewind" gives `rewind`.
- **media.now**: "what's playing", "what song is this", "who sings this", "¿cómo se llama esta canción?".
- **info.date**: "what day is Christmas" gives datetime `christmas`. "How many days until Christmas" and
  "when is Halloween" give the day as datetime, without until, for, para or hasta.
- **info.briefing**: "brief me", "how's my day looking", "what's my day like today", "resumen del día", "¿cómo se
  presenta el día?". It is about the whole of today. "What do I have today" and "how does my Monday look" are
  `calendar.query`.
- **convert.units**: currencies count as units: "20 euros to dollars" → quantity `20`, unit_from `euros`, unit_to
  `dollars`. A rate names one or both: "what's the euro at" → unit_from `euro`; "the exchange rate for the yen" →
  `yen`. Time-zone conversions are `out_of_scope`.
- **translate.text**: "translate X to Y", "how do you say X in Y", "what does X mean in Y", "the Y word for X".
  `search_query` is the words to translate, verbatim. The source language, if named, is not a slot.
- **maps.parking**: "I parked here", "remember where I parked", "where's my car". Looking for a car park is
  `maps.search`. Dictating the place ("note that I'm on level 3") is `note.create`.
- **cardo.cancel**: "undo", "undo that", "deshazlo" belong here.
- **cardo.settings**: "change the language", "speak Spanish", "learn my voice again", "delete my voice", "change the
  wake word", "stop going online", "open your settings". "Open settings" alone is `app.open`.
- **chitchat.greeting**: "how are you" counts. Opinions and "I love you" are `out_of_scope`.
- **chitchat.joke**: any request for a joke or to be made to laugh, with or without a subject. Stories, riddles, songs, poems and fun
  facts are `out_of_scope`.
- **out_of_scope**: what neither Cardo nor a web page can do or answer for the user: smart home, shopping, bookings, payments, posting,
  creative writing, stories and songs, private decisions ("should I quit my job"), Cardo's tastes and feelings,
  statements, bare nouns, and noise. Keyword traps belong here: they mention alarm, call, music and so on without
  asking for that action.

---

## 4. Slot types: what each span covers

Slot classes:
- **Dictated** (verbatim): `message_body`, `note_text`, `task`.
- **Name/title** (G2 applies): `contact`, `app_name`, `messaging_app`, `email_subject`, `event_title`,
  `label`, `list_name`, `location`, `place`, `destination`, `language`, `search_query`, `media_query`.
- **Keyword** (just the key word or words): `number_label`, `camera_mode`, `on_off`, `volume_stream`,
  `ringer_mode`, `setting`, `media_action`, `travel_mode`, `unit_from`, `unit_to`.
- **Clause**: `trigger`.
- **Expression**: `datetime`, `new_datetime`, `recurrence`, `duration`, `phone_number`, `level`, `quantity`, `expression`.

Numbers may be digits or words in every slot type ("7:30", "seven thirty", "siete y media").

### `datetime` — when (clock time, date, part of day, relative offset, range)

- **Includes its temporal introducer.** EN: at, on, in, around, about, this, next, the. ES: a, a las, a la,
  al, el, la, en, dentro de, por la, sobre, hacia, a eso de, como a. In "in 20 minutes" or "dentro de 20
  minutos" the introducer is what makes the time relative, so it must be in the span.
- **Excludes** a leading for, para, by, until, till, hasta, before, after, antes de, después de, desde,
  starting. These words are outside even when a time follows them.
- **One span for one contiguous time reference**: date, time and day-part together, including the words that
  join them (at, a las, de la, por la, y, for, para). A range is one span that includes its opener: "from 3
  to 5", "de 3 a 5", "between monday and wednesday", "entre el lunes y el miércoles". If other words separate
  two parts, label two spans. A joiner inside a span stays in it and a leading one is out: `alarm tomorrow
  for 7` → `tomorrow for 7`, while `alarm for 7` → `7`.
- Words like now, today, tonight, later, christmas, ahora, hoy, esta noche and luego are datetimes where the
  intent allows one. "today's" is a single word (G4).
- Recurrence words are not datetime (see `recurrence`).
- Examples:
  - `wake me up tomorrow at 7:30` → `tomorrow at 7:30`
  - `pon una alarma para las siete y media de la mañana` → `las siete y media de la mañana`
  - `recuérdame dentro de 20 minutos que saque la ropa` → `dentro de 20 minutos`

### `new_datetime` — the time to move something to (alarm.control, calendar.control)

- Same edges as `datetime`: "to", "until", "para" and "hasta" are outside, while "a las", "a la", "al" and "el" are in.
- What says which alarm or event it is stays `datetime`; only the target is `new_datetime`. In "from 7 to 8" and
  "de las 7 a las 8" they are two spans.
- An amount to shift by is a `new_datetime` too, with later, earlier, más tarde or antes when they are said:
  `retrasa la alarma media hora` → `media hora`.
- Examples:
  - `move my 7 am alarm to 8` → datetime `7 am`, new_datetime `8`
  - `cambia la alarma de las 7 a las 8` → datetime `las 7`, new_datetime `a las 8`
  - `pasa la reunión con ana al viernes` → event_title `reunión con ana`, new_datetime `al viernes`
  - `push my alarm an hour later` → new_datetime `an hour later`

### `trigger` — the condition that fires a reminder (reminder.create)

- The clause after when, once, as soon as, next time, cuando, en cuanto or la próxima vez que, without that
  introducer, and with its subject and verb. After "al" it starts at the infinitive.
- Any condition counts, not only the ones Cardo can use today.
- Examples:
  - `remind me to call mum when i get home` → task `call mum`, trigger `i get home`
  - `en cuanto salga del trabajo recuérdame comprar pan` → trigger `salga del trabajo`, task `comprar pan`
  - `recuérdame al llegar a casa poner la lavadora` → trigger `llegar a casa`, task `poner la lavadora`

### `list_name` — which list (reminder.create, reminder.list, reminder.cancel)

- The name without "list" or "lista de" and without articles or possessives: "my shopping list" → `shopping`,
  "la lista de la compra" → `compra`, "the list called holidays" → `holidays`, "my to-do list" → `to-do`.
- Example: `añade pilas a la lista del súper` → task `pilas`, list_name `súper`

### `language` — what to translate into (translate.text)

- The language word: french, japanese, brazilian portuguese, francés, inglés. It excludes to, into, in, al, a and en.
- Examples:
  - `translate good morning to french` → search_query `good morning`, language `french`
  - `cómo se dice en inglés mariposa` → language `inglés`, search_query `mariposa`

### `recurrence` — how often

- The repetition marker plus the unit it repeats: every day, every monday, every morning, daily, weekdays,
  on weekdays, on weekends, every other day, todos los días, cada lunes, todas las mañanas, entre semana, de
  lunes a viernes, los fines de semana, los lunes. Leading on, los and de stay inside the span.
- A clock time, or a day-part introduced by a preposition, that follows the unit is a separate `datetime`. A
  bare day-part word directly after the unit stays in the recurrence.
- Examples:
  - `alarm every weekday at 6:45` → recurrence `every weekday`, datetime `at 6:45`
  - `todos los lunes por la mañana` → recurrence `todos los lunes`, datetime `por la mañana`
  - `every monday morning` → recurrence `every monday morning`

### `duration` — how long

- The amount and its unit, including a leading article or numeral ("an hour", "half an hour", "media hora",
  "una hora y media", "10 min", "1h30").
- **Excludes** for, of, de, durante, during, por, lasting, que dure. A relative "in 10 minutes" or "dentro de
  10 minutos" is a `datetime`, not a duration.
- `timer.set` uses only duration. `calendar.create` uses it for the event's length, and `device.dnd` for how
  long. In `media.control` it is how far to jump.
- `timer.show` and `timer.control` use it for the length that names a timer; `timer.control` also for the
  time to add or set.
- Examples:
  - `set a timer for 10 minutes` → `10 minutes`
  - `pon un temporizador de hora y media` → `hora y media`
  - `do not disturb for two hours` → `two hours`

### `phone_number`

- The digits or number words, including a leading "+", "plus" or "más" and the country code. Grouping and
  dashes are kept as normalized.
- **Excludes** number, the number, número, el número, al, a.
- Examples:
  - `call 612 345 678` → `612 345 678`
  - `llama al más treinta y cuatro seis uno dos` → `más treinta y cuatro seis uno dos`

### `contact` — a person (or a saved business or alias)

- The name, nickname or relation word as spoken, including titles and honorifics (dr, doctor, doctora, mr,
  mrs, señor, señora, don, doña). A relation word with a name stays together ("sister lucía", "tía carmen").
- **Excludes** G1 and G2 words (to, with, a, al, con, para, my, mi, the, la...) and the words contact or
  contacto.
- A possessive is one word (G4): "mom's", "ana's".
- Examples:
  - `llama a mi madre al móvil` → contact `madre`, number_label `móvil`
  - `text my sister Lucía that dinner's ready` → `sister lucía`
  - `call Dr. Pérez` → `dr pérez`

### `number_label` — which of the contact's numbers

- The label word only: mobile, cell, home, work, office, landline, other, móvil, celular, casa, trabajo,
  oficina, fijo.
- **Excludes** number, phone, line, número, teléfono, línea, and G1/G2 words.
- Examples:
  - `call Ana on her cell phone` → `cell`
  - `llama a Pedro al número del trabajo` → `trabajo`

### `message_body` — the words to send

- **Verbatim**: everything the user dictates, as spoken. Pronouns are not rewritten and any times or names
  inside stay in the body.
- **Excludes only the introducer** directly before the body: that, saying, say, says, to say, telling
  him/her/them, tell him/her/them, with the message, the message, message, to (an instruction: "tell Ana to
  call me"), que, diciendo, diciéndole, diciendo que, y dile que, y ponle, con el mensaje, el mensaje,
  mensaje. **Kept:** if, whether, si, and question words. A second "que" inside the body is body.
- The body ends at the end of the utterance. It stops earlier only if a recipient or messaging app phrase
  follows it ("… to Ana", "… por WhatsApp"), or a politeness word at the very end (G3).
- Examples:
  - `text Ana that I'll be late to the meeting` → `i'll be late to the meeting`
  - `dile a Pedro que me llame cuando salga` → `me llame cuando salga`
  - `ask Ana if she's coming tonight` → `if she's coming tonight`

### `messaging_app`

- The app word only, as spoken and in any form: whatsapp, whatsapps, wasap, guasap, telegram, signal, sms. A
  verb form counts if it names the app ("WhatsApp Ana", "wasapéale").
- In `message.read` the email words count too: email, emails, mail, inbox, correo, correos, bandeja de entrada.
- Generic words (message, text, mensaje, texto) are **not** labelled. Excludes on, via, by, through, por,
  en, con, de.
- Examples:
  - `send a WhatsApp to Ana` → `whatsapp`
  - `mándale un mensaje por Telegram a Luis` → `telegram`

### `email_subject`

- The subject after its introducer: about, regarding, re, subject, with (the) subject, titled, sobre, acerca
  de, asunto, con (el) asunto, con el título. G2 applies.
- Examples:
  - `email Ana about the budget meeting` → `budget meeting`
  - `escribe un correo a Luis con asunto factura de octubre` → `factura de octubre`

### `location` — where an event happens (calendar.create only)

- The place name or noun phrase. Excludes at, in, en, the, la and the other G1/G2 words.
- Examples:
  - `lunch with Marta tomorrow at 2 at the office` → `office`
  - `cena el sábado en casa de Ana` → `casa de ana`

### `event_title` — the event's name (calendar.create, calendar.query, calendar.control)

- What the event is, including its companions ("meeting with john", "cena con amigos"). It excludes "an
  event / appointment called / named / titled", "un evento llamado / que se llame / con el título", and G2
  words.
- In `calendar.create`, the bare words event, evento, calendar event and "something / algo" are not a title.
  Meeting, reunión, appointment and cita are titles.
- In `calendar.query` and `calendar.control` the title only has to find the event, so it leaves out the generic
  noun: "dentist appointment" and "cita con el dentista" → `dentist`, `dentista`; "budget meeting" → `budget`. "Meeting with
  Ana" / "reunión con Ana" stays whole. A bare meeting, appointment, event, reunión, cita or evento is not labelled.
- Examples:
  - `schedule a meeting with John on Friday at 3` → `meeting with john`
  - `crea un evento llamado revisión del coche mañana a las 9` → `revisión del coche`

### `task` — what to be reminded of (reminder.create, reminder.cancel)

- **Verbatim** after the introducer. It excludes to, that, about, of, que, de, lo de, para, and "the reminder
  to / el recordatorio de" in a cancel.
- For a list it is the item, without a leading article or possessive ("quita la leche de la lista" → `leche`).
- When to be reminded is the `datetime` (and `recurrence`), not the task, even when it sits at the end. A
  time that is clearly part of the thing to do ("the 5 pm train") stays in the task.
- Examples:
  - `remind me to call mom tomorrow at 5` → task `call mom`, datetime `tomorrow at 5`
  - `recuérdame mañana que tengo que llevar el coche al taller` → task `tengo que llevar el coche al taller`
  - `remind me about the dentist on Friday` → task `the dentist`, datetime `on friday`

### `note_text` — what to save (note.create)

- **Verbatim** after the introducer. It excludes that, saying, que, "a note / una nota", "note:", and the
  verb (note, write down, take a note, jot down, apunta, anota, toma nota, guarda una nota).
- Examples:
  - `note that the wifi code is 4471` → `the wifi code is 4471`
  - `apunta que el vuelo sale a las 6` → `el vuelo sale a las 6`

### `label` — an alarm or timer's name (set, show and control)

- The name after called, named, labelled, for, llamada, llamado, que se llame, con la etiqueta, para, or
  before the noun ("pasta timer" → `pasta`). G2 applies.
- Examples:
  - `set a 10 minute timer for the pasta` → duration `10 minute`, label `pasta`
  - `alarma a las 6 para el gimnasio` → label `gimnasio`

### `app_name`

- The app's name. It excludes the generic words app, application, aplicación and the "the X app" / "la app
  de X" frame, unless app is part of the name (App Store). G2 applies.
- In `media.play` it is the app to play in ("on Spotify", "en YouTube").
- Examples:
  - `open the Uber app` → `uber`
  - `abre Google Maps` → `google maps`

### `camera_mode`

- The mode word: photo, picture, pic, selfie, video, front, foto, selfie, vídeo, frontal. Excludes camera,
  cámara, take, hazme and G1/G2 words.
- Examples:
  - `take a selfie` → `selfie`
  - `abre la cámara frontal` → `frontal`

### `on_off`

- The single word that decides on or off. In English that is the particle ("on" / "off", never the verb
  turn or switch) or the verbs enable, disable, activate, deactivate, toggle. In Spanish it is the verb as
  spoken, clitics included (enciende, prende, apaga, activa, desactiva, quita, pon, conecta, desconecta,
  apágala, actívalo), or a participle (encendido, apagado).
- Examples:
  - `turn the flashlight off` → `off`
  - `activa el bluetooth` → on_off `activa`, setting `bluetooth`

### `level` — a numeric volume or brightness level

- The number with an optional percent marker ("%", percent, per cent, por ciento) or "out of ten". It
  excludes to, at, al, a, en, level and nivel.
- max, maximum, full, min, half, máximo, mínimo and mitad are **not** levels. The builder reads them as
  actions.
- Examples:
  - `set the volume to 70%` → `70%`
  - `brillo al cincuenta por ciento` → `cincuenta por ciento`

### `volume_stream`

- The stream word as spoken: media, music, ring, ringer, ringtone, alarm, call, notifications, multimedia,
  música, timbre, tono, alarma, llamada, notificaciones. It excludes volume, volumen, de, del and de la.
- Examples:
  - `turn up the ringtone volume` → `ringtone`
  - `baja el volumen de la alarma` → `alarma`

### `ringer_mode`

- The mode word, including Spanish verb forms: silent, silence, mute (with the phone or ringer as object),
  vibrate, vibration, normal, sound, silencio, silencioso, silencia, vibración, vibrar, sonido. It excludes
  mode and modo.
- A negated mode keeps the mode word ("turn off silent mode" → `silent`); the builder handles the negation.
- Examples:
  - `put my phone on vibrate` → `vibrate`
  - `pon el móvil en silencio` → `silencio`

### `setting` — the panel (device.panel only)

- The setting's full name as spoken, including mode, modo, data, datos, saver and ahorro. It excludes
  settings, ajustes, configuración, panel and G1/G2 words.
- Examples:
  - `turn on airplane mode` → `airplane mode`
  - `abre los ajustes de datos móviles` → `datos móviles`

### `media_action` (media.control only)

- The action word: play, pause, resume, continue, stop, next, skip, previous, back, pausa, para, detén,
  reanuda, continúa, siguiente, pasa, salta, anterior, atrás. It excludes object nouns (song, track,
  the music, canción, la música).
- Examples:
  - `skip this song` → `skip`
  - `pon la canción anterior` → `anterior`

### `media_query` — what to play

- The content description after the play verb. G2 applies, and leading quantifiers (some, a bit of, algo
  de, un poco de) are stripped too. Artist, genre, "by …", "de …" and generic nouns stay when more content
  follows ("music by adele").
- A bare generic word ("music", "música", "something", "algo", "a song", "canciones") is not labelled.
- Trailing app or device phrases ("on Spotify", "en el altavoz") are excluded. The app is `app_name`.
- Examples:
  - `play some jazz on Spotify` → media_query `jazz`, app_name `spotify`
  - `pon la última de Rosalía` → `última de rosalía`
  - `play The Beatles` → `the beatles`

### `place` — location for info.time and weather.query

- The city, region or country. G1/G2 apply ("the UK" → `uk`), but articles that belong to the name stay
  (`la paz`, `los ángeles`). Here, there, outside, aquí and fuera are **not** places.
- Examples:
  - `what time is it in Tokyo` → `tokyo`
  - `¿va a llover mañana en Ciudad de México?` → place `ciudad de méxico`, datetime `mañana`

### `expression` — the maths (calc.evaluate only)

- From the first term to the last, including a leading article that opens the expression ("el 15% de 80",
  "the square root of 144"). It excludes the question frame (what's, what is, how much is, calculate,
  cuánto es, cuánto son, calcula, dime) and a trailing equals, igual or "es igual a".
- Examples:
  - `what's 15% of 80` → `15% of 80`
  - `¿cuánto es el 15 por ciento de 80?` → `el 15 por ciento de 80`

### `quantity`, `unit_from`, `unit_to` (convert.units only)

- `quantity` is the number only (digits or words, decimals, fractions, "and a half", "y medio"). "a", "an",
  "un" and "una" are labelled as the quantity when they mean one.
- `unit_from` is the unit of the given quantity, wherever it is spoken. `unit_to` is the target unit. Both
  are the full unit phrase (degrees fahrenheit, grados centígrados, square meters, km/h, fluid ounces). They
  exclude to, in, into, en, a, de, the, "how many" and cuántos.
- A fused number+unit word ("5km") is labelled whole as `quantity`. `unit_from` is then left unlabelled.
- Examples:
  - `convert 5 km to miles` → quantity `5`, unit_from `km`, unit_to `miles`
  - `¿cuántos gramos son 3 libras?` → quantity `3`, unit_from `libras`, unit_to `gramos`
  - `how many grams in a pound` → quantity `a`, unit_from `pound`, unit_to `grams`

### `search_query` — web.search, maps.search, knowledge.query, translate.text and note.show

- **web.search**: what to search for, after the search verb and its for, about, on, sobre or de. It excludes
  engine and site phrases (on google, on the web, en internet, en google, on youtube). G2 applies.
  When the request is a bare question, the span is the whole question from its question word ("why is the sky blue").
- **knowledge.query**: the thing asked about, as an encyclopedia would title it, without the question frame.
  - The property asked for is outside: capital, population, height, age, president, author, inventor, history, score,
    result, match, stock price, news. `what's the capital of australia` → `australia`, `who wrote don quixote` →
    `don quixote`, `did the lakers win` → `lakers`, `the history of the telephone` → `telephone`.
  - A category word before a title is outside: `who wrote the song yesterday` → `yesterday`.
  - Relative words are outside: next, last, latest, current, próximo, último, actual. A year or qualifier that belongs to the name is in:
    `who won the 2010 world cup` → `2010 world cup`.
  - A superlative or a first is the whole phrase: `biggest country in the world`, `first person on the moon`.
  - Two things compared are one span with what joins them: `jazz and blues`.
  - "What's in the news", "how's the stock market" and "who won the game last night" name no thing, so they carry no slot.
- **translate.text**: the words to translate, verbatim, wherever they are.
- **note.show**: what the note is about, after about, sobre, de or for. G2 applies.
- **maps.search**: what to find. Proximity words at the edges are excluded because the map already centers
  on the user: near me, nearby, around here, close by, nearest, closest, cerca, cerca de aquí, cerca de mí,
  por aquí, más cercano/a. A named area ("in Seville", "en el centro") is part of the query.
- Examples:
  - `search for cheap flights to Rome` → `cheap flights to rome`
  - `busca en google cómo hacer paella` → `cómo hacer paella`
  - `find the nearest pharmacy` → `pharmacy`

### `destination` (maps.directions)

- The place to go. G1/G2 and the proximity words of maps.search are excluded. "home", "casa", "work" and
  "trabajo" are destinations.
- Examples:
  - `take me home` → `home`
  - `cómo llego a la Plaza Mayor en metro` → destination `plaza mayor`, travel_mode `metro`

### `travel_mode` (maps.directions)

- The mode word without its preposition: car, driving, bus, train, metro, transit, public transport, bike,
  walking, foot, coche, carro, auto, autobús, metro, transporte público, bici, andando, caminando, pie. A verb
  that carries the mode counts too ("walk to", "drive me").
- Examples:
  - `directions to the airport by bus` → `bus`
  - `cómo voy al museo a pie` → `pie`

---

## 5. Boundary rules for confusable intents

Apply these in order. The first one that matches decides the intent.

1. **alarm.set vs timer.set vs reminder.create.** An explicit word decides: alarm, alarma, despertador or
   wake me / despiértame → `alarm.set`. Timer, temporizador, countdown or cuenta atrás → `timer.set`.
   Remind, recuérdame, avísame, reminder, recordatorio or "don't let me forget" → `reminder.create`. With no
   keyword, a bare duration ("10 minutes") is `timer.set` and a bare clock time ("7 am") is `alarm.set`.
2. **reminder.create vs note.create vs calendar.create.** Being told later about something to do is a
   reminder. Storing text with no trigger (note, apunta, anota, write down) is a note. Something that
   happens at a time and blocks the calendar (schedule, add to my calendar, agenda, meeting, appointment,
   cita, reunión) is an event.
3. **message.send vs message.reply vs email.compose.** Email, mail or correo → `email.compose`. A named
   recipient or a number → `message.send`, even after "reply to". Reply, respond or contesta with no
   recipient → `message.reply`. A pronoun is not a recipient: "reply to her saying …" is `message.reply`, and
   "tell her I'm late" / "dile que llego tarde" is `message.send` with no `contact` span (the dialog asks who).
4. **call.last vs call.history.** Placing a call (redial, call back, devuelve la llamada) → `call.last`.
   Seeing or hearing who called → `call.history`.
5. **media.control vs media.play vs device.volume.** Loudness (louder, quieter, volume, mute or unmute the
   sound or music) → `device.volume`. Specific content or "play music" → `media.play`. Transport actions on
   what is playing ("play" or "resume" alone, pause, next, previous, "stop the music") → `media.control`.
6. **device.panel vs device.flashlight / device.dnd / device.ringer.** The flashlight, Do Not Disturb and
   the silent/vibrate/normal ringer always go to their own intents, never to `device.panel`. The panel only
   covers the nine settings in §3. Muting the phone or ringer is `device.ringer`, and muting sound or media
   is `device.volume`.
7. **cardo.cancel vs cardo.no vs media.control "stop" vs stopwatch.stop vs alarm, timer, event or call.**
   - cancel, never mind, forget it, nothing, that's all, déjalo, olvídalo, cancela, nada, bare "stop" / "para"
     / "basta", be quiet, cállate → `cardo.cancel`.
   - A plain negative answer ("no", "no thanks", "mejor no") → `cardo.no`. A "no" followed by a cancel word
     ("no, forget it") → `cardo.cancel`.
   - "Stop" with media named ("stop the music", "para la canción") → `media.control`.
   - "Stop" with the stopwatch or cronómetro named → `stopwatch.stop`.
   - Stopping, cancelling or pausing a timer → `timer.control`. Stopping, cancelling or turning off an alarm →
     `alarm.control`.
   - Cancelling or moving a named event, meeting or appointment → `calendar.control`. A reminder or a list item →
     `reminder.cancel`.
   - Ending or refusing a call → `call.control`.
8. **info.time with a place vs weather.query.** Time, hour or hora → `info.time`. Weather, temperature,
   rain, cold, heat, forecast, umbrella, tiempo (meaning weather), llover or frío → `weather.query`.
9. **calc.evaluate vs convert.units.** A quantity with a source unit and a target unit → `convert.units`.
   Pure arithmetic or percent → `calc.evaluate`.
10. **maps.search vs maps.directions vs web.search.** Getting somewhere (directions, navigate, take me, how
    do I get to, cómo llego, llévame, how far is) → `maps.directions`. Finding a physical place or business
    (find, where is, nearest, busca una farmacia) → `maps.search`. An explicit search request about anything
    else → `web.search`.
    A getting-there verb wins over "nearest": "take me to / directions to / llévame a la … más cercana" →
    `maps.directions`, with the proximity words outside `destination`.
11. **web.search vs knowledge.query vs out_of_scope.**
    - An explicit request to search (search, look up, google, search the web/internet for, busca, búscame, googlea,
      mira en internet) is always `web.search`, whatever follows: "look up the population of Japan". A capability
      intent still wins when it can answer: "look up the weather in Paris" → `weather.query`, "search what time it
      is in Tokyo" → `info.time`, "find Laura's phone number" → `contact.query`.
    - A question about one public thing is `knowledge.query`: what or who it is, its properties, what it is made of or
      how it works, when it happened, who won, live scores, the stock market, the news.
    - A question that needs a web page and not an encyclopedia entry is `web.search`, with the whole question as
      `search_query`: why something is so, how to do something ("how do I tie a tie", "cómo se hace una
      tortilla"), recipes, prices of things to buy, recommendations ("which phone is best"), spelling, synonyms and rhymes.
    - Everything else is `out_of_scope` (§3).
    - "Where is X" for a place is `maps.search`, and "how far is X" is `maps.directions`, except for the moon and the like.
12. **app.open vs everything else.** "Open X" is `app.open` unless X is the camera (`camera.open`), a panel
    setting (`device.panel`), Cardo's own notes (`note.show`), a list (`reminder.list`), the inbox (`message.read`) or Cardo's
    settings (`cardo.settings`).
13. **contact.query vs call.contact vs knowledge.query.** Asking to see or hear somebody's details is
    `contact.query`; calling them is `call.contact`. A relation word or a plain first name is a contact. Dates and
    places of public figures are `knowledge.query`.

---

## 6. Notes for template and value authors

These notes affect only how the training data is generated, not what is labelled. Held-out authors can skip
this section.

- **Placeholders**: `{slot_type}` or `{slot_type.variant}`, for example `{contact}` or `{contact.relation}`.
  A variant draws from `values/<lang>/<slot_type>.<variant>.txt` and is labelled as the slot type. Use
  variants when a template's grammar only fits some value forms. Examples: `{datetime.bare}` after for or
  para, relation words after my or mi, Spanish `{task.inf}` after recuérdame and `{task.subj}` after que,
  `{contact.possessive}` for ana's.
- **Value lines are spans** exactly as §4 defines them. So datetime values carry their own introducers ("at
  7 pm", "a las siete", "dentro de 20 minutos", "el viernes"), and templates must not write at, on, in, a
  las or el right before `{datetime}`. Words that §4 excludes (for, para, to, que, the personal a) are
  written in the template.
- **Placeholders are standalone words.** Never glue letters, digits or kept symbols to a placeholder
  (`{contact}'s` and `{quantity}km` are wrong). Punctuation next to a placeholder is fine.
  `test_templates.py` checks this.
- Templates may use capitals and punctuation. The generator adds the lowercase/no-punctuation ASR variants.
- A template line must not appear under two intents (the check runs after normalization, with placeholders
  kept).

---

## 7. Notes for consumers (Kotlin `CommandBuilder` and parsers)

The spans above reach the rule parsers of `:brain` unchanged. These are the conventions they must accept:

- `datetime` and `recurrence` spans may start with an introducer: at, on, in, around, about, this, next, the, a,
  a las, a la, al, el, la, en, dentro de, por la, sobre, hacia, a eso de, como a. A range span ("from 3 to 5", "de 3 a 5", "between
  monday and wednesday") gives the start, and the end can give a duration. `new_datetime` follows the same rules. In `device.dnd`, a datetime is an
  end time ("until 8" was labelled `8`). Several datetime spans in one utterance belong together and should
  be merged.
- `contact` may be a relation word plus a name ("sister lucía", "tía carmen"). Try the name alone as well. A
  trailing `'s` (G4) should be stripped before matching. For `email.compose`, `contact` may be a spoken
  address ("ana at gmail dot com", "ana arroba gmail punto com"): reassemble it (at / arroba → `@`, dot /
  punto → `.`) or match the part before "at" / "arroba" against the contacts. A pronoun recipient ("tell her …")
  leaves `contact` empty.
- `search_query` in `knowledge.query` and `contact` in `contact.query` and `call.history` may end in `'s` (G4): strip it before the lookup.
- `trigger` may be any clause ("i get home", "llegar a casa", "i see ana"). `task` may start with a verb or a noun.
- `quantity` may be "a / an / un / una" (= 1) or a fused number+unit word ("5km"); split the unit off if so.
- `expression` may start with el, la or the. `level` may carry "por ciento", "percent" or "out of ten".
- `on_off` in Spanish is a verb (activa, apaga, quita, pon…). `ringer_mode` may be negated by surrounding
  words (off, quita, desactiva → NORMAL).
- `travel_mode` may be a bare "foot" or "pie" (from "on foot" / "a pie"), or a verb (walk, drive).
- Speaker / altavoz, "missed" / perdidas, max / mínimo, up / down and "next" (calendar) are keywords in the
  text, not slots.
