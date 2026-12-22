"""Sentences for the training of the English voices: everyday ones from Tatoeba (CC BY 2.0) and what an assistant says.

    python texts_en.py <sentences of Tatoeba, tsv> <work folder>/texts.txt

9,000 lines of two to four sentences, 8 to 14 seconds of speech each. Numbers are written in words.
"""
import random
import re
import sys
from pathlib import Path

rng = random.Random(22)
OK = re.compile(r"^[A-Z][a-zA-Z ,;:'?!.]+[.?!]$")
NO = re.compile(r"\b(fuck\w*|shit|bitch|bastard|kill\w*|murder\w*|dead|die[ds]?|suicid\w*|rap(e|ed|ist)|hitler|nazi\w*|sex\w*|drugs?|god|jesus|whore|slut|damn|ass|stupid|idiot|"
                r"Tom|Mary|Boston|Sami|Layla|Ziri|Yanni|Skura|Esperanto|Algerian?|Kabyle\w*|Berber\w*|Fadil|Dan|Linda|Mennad|Rima|Walid|Boldi|Martino|Nuja|Baya|Edmundo|Gunter|John|black|white (men|people|women)|muslims?|jew\w*|christians?|catholic\w*|racis\w*|gay|lesbian|meh)\b", re.I)
ONES = "zero one two three four five six seven eight nine ten eleven twelve thirteen fourteen fifteen sixteen seventeen eighteen nineteen".split()
TENS = "x x twenty thirty forty fifty sixty seventy eighty ninety".split()


def num(n: int) -> str:
    if n < 20:
        return ONES[n]
    if n < 100:
        return TENS[n // 10] + (f"-{ONES[n % 10]}" if n % 10 else "")
    if n < 1000:
        return f"{ONES[n // 100]} hundred" + (f" {num(n % 100)}" if n % 100 else "")
    return f"{num(n // 1000)} thousand" + (f" {num(n % 1000)}" if n % 1000 else "")


NAMES = "Anna Laura David Sarah James Emily Michael Olivia Daniel Grace Peter Julia Thomas Kate Ben Alice George Helen Matthew Sophie Oliver Chloe Henry Rachel Andrew Zoe Victor Hannah".split()
CITIES = "Seville,Madrid,Chicago,Seattle,Denver,Austin,Portland,New York,London,Edinburgh,Dublin,Toronto,Sydney,Paris,Lisbon,Rome,Zurich,Tokyo,Philadelphia,Nashville".split(",")
DAYS = "Monday Tuesday Wednesday Thursday Friday Saturday Sunday".split()
MONTHS = "January February March April May June July August September October November December".split()
NTH = "first second third fourth fifth sixth seventh eighth ninth tenth eleventh twelfth thirteenth fourteenth fifteenth twentieth twenty-first twenty-third thirtieth".split()
WHAT = "the dentist|the team meeting|lunch with {n}|dinner with {n}|your English class|the car inspection|the basketball game|the doctor's appointment|{n}'s birthday|the concert".split("|")
TASKS = "take out the trash|buy bread and milk|call {n}|water the plants|pick up the laundry|make dinner|take your medicine|close the windows|pay the electricity bill|send the report|charge the car".split("|")
SKY = "sunny|mostly clear|partly cloudy|cloudy with light rain|stormy in the afternoon|foggy early in the morning|windy|snowy in the mountains".split("|")
SHOPS = "pharmacy|gas station|supermarket|bakery|garage|train station|coffee shop|library".split("|")


def clock() -> str:
    h = rng.randint(1, 12)
    return rng.choice([f"{num(h)} o'clock", f"{num(h)}", f"half past {num(h)}", f"a quarter past {num(h)}", f"a quarter to {num(h)}", f"{num(h)} fifteen", f"{num(h)} thirty", f"{num(h)} forty-five", f"{num(h)} oh five", f"ten to {num(h)}"])


def name() -> str:
    return rng.choice(NAMES)


def fill(options: list[str]) -> str:
    return rng.choice(options).format(n=name())


def cap(s: str) -> str:
    return s[0].upper() + s[1:]


def cardo() -> str:
    mins, deg = rng.choice([2, 3, 5, 7, 10, 12, 15, 20, 25, 30, 40, 45, 50]), rng.randint(20, 98)
    day, part = rng.choice(DAYS), rng.choice(["in the morning", "in the afternoon", "in the evening"])
    a, b = rng.randint(3, 99), rng.randint(3, 99)
    return rng.choice([
        lambda: f"Okay, your timer is set for {num(mins)} minutes.",
        lambda: f"I'll let you know in {num(mins)} minutes.",
        lambda: f"Your alarm is set for {clock()} {rng.choice(['tomorrow', 'on ' + day])} {part}.",
        lambda: f"Do you want me to delete the alarm at {clock()}?",
        lambda: f"You have {num(rng.randint(2, 9))} missed calls. The last one is from {name()}.",
        lambda: f"I found {num(rng.randint(2, 5))} contacts called {name()}. Which one do you want to call?",
        lambda: f"Calling {name()}.",
        lambda: f"Should I call {name()} or {name()}?",
        lambda: f"Message to {name()}: {rng.choice(['I am running late, see you at ' + clock(), 'I just got home', 'thank you for everything', 'what time shall we meet?', 'I left five minutes ago', 'I am looking for a parking spot'])}. Shall I send it?",
        lambda: "Message sent.",
        lambda: f"{name()} says: {rng.choice(['see you at the square', 'do not wait for me for dinner', 'I made the reservation', 'I arrived safely', 'could you buy some bread?'])}. Do you want to reply?",
        lambda: f"{rng.choice(['Tomorrow', 'Today', 'On ' + day])} in {rng.choice(CITIES)} it will be {rng.choice(SKY)}, with a high of {num(deg)} degrees and a low of {num(max(deg - rng.randint(8, 20), 0))}.",
        lambda: f"Right now it's {num(deg)} degrees in {rng.choice(CITIES)}.",
        lambda: f"Do you need an umbrella? {rng.choice(['Yes, it will rain from ' + clock() + '.', 'No, it is not going to rain today.'])}",
        lambda: f"Your next appointment is {fill(WHAT)}, on {day} at {clock()}.",
        lambda: f"On {day}, {rng.choice(MONTHS)} {rng.choice(NTH)}, you have {fill(WHAT)}.",
        lambda: f"I'll remind you to {fill(TASKS)} {rng.choice(['tomorrow', 'on ' + day, 'every ' + day, 'every day'])} at {clock()}.",
        lambda: f"I added {rng.choice(['rice', 'oranges', 'sugar', 'lettuce', 'onions', 'apples', 'orange juice', 'olive oil', 'cereal'])} to your shopping list.",
        lambda: f"{cap(num(a))} times {num(b)} is {num(a * b)}.",
        lambda: (lambda p, q: f"{cap(num(p))} percent of {num(q)} is {num(p * q // 100)}.")(rng.randint(5, 60), rng.choice([100, 200, 300, 500, 800, 1200])),
        lambda: f"It's {clock()} in {rng.choice(CITIES)}.",
        lambda: f"The nearest {rng.choice(SHOPS)} is {num(rng.choice([2, 3, 4, 5, 6, 7, 9, 10, 12, 15]))} minutes away on foot. Do you want directions?",
        lambda: f"Turn {rng.choice(['left', 'right'])} in {num(rng.choice([50, 100, 200, 300, 500]))} feet and go straight on until the roundabout.",
        lambda: rng.choice(["Done. The flashlight is on.", "I turned off the flashlight.", "I turned the volume up.", "I lowered the brightness.", "Bluetooth is on.", "Airplane mode is off.", "Your phone is on silent."]),
        lambda: rng.choice(["Sorry, I didn't catch that. Could you say it again?", "I didn't hear anything. Could you repeat that?", "Anything else?", "You're welcome.", "How can I help?", "Okay, never mind.", "Yes, go ahead.", "Sure.", "Right away."]),
        lambda: rng.choice(["I can't change that setting myself, but I've opened the right page for you.", "I need the internet for that, and there's no connection right now.", "I need permission to see your contacts. I'll open the settings.", "Unlock your phone and I'll go on with the message.", "I don't have a number for that contact.", "I can't do that yet."]),
        lambda: f"Playing {rng.choice(['your dinner playlist', 'the radio', 'your favorite songs', 'Yesterday, by the Beatles', 'some jazz'])}.",
    ])()


def main() -> None:
    pool = set()
    for line in Path(sys.argv[1]).open(encoding="utf-8"):
        s = line.rstrip("\n").split("\t")[2].strip()
        if 18 <= len(s) <= 95 and OK.match(s) and not NO.search(s) and s.count(".") <= 1:
            pool.add(s)
    pool = sorted(pool)
    rng.shuffle(pool)
    questions, everyday = iter([s for s in reversed(pool) if s.endswith("?")]), iter(pool)
    out, seen = [], set()
    while len(out) < 9000:
        parts, target = [], rng.randint(95, 190)
        own = rng.random() < 0.45
        while sum(map(len, parts)) < target:
            parts.append(cardo() if own else next(questions) if rng.random() < 0.2 else next(everyday))
        s = " ".join(parts)
        if s not in seen and len(s) <= 260:
            seen.add(s)
            out.append(s)
    Path(sys.argv[2]).write_text("\n".join(out).replace("?.", "?") + "\n", encoding="utf-8")


if __name__ == "__main__":
    main()
