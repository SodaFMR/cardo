"""Sentences for the training of the Spanish voices: everyday ones from Tatoeba (CC BY 2.0) and what an assistant says.

    python texts_es.py <sentences of Tatoeba, tsv> <work folder>/texts.txt

9,000 lines of two to four sentences, 8 to 14 seconds of speech each. Numbers are written in words.
"""
import random
import re
import sys
from pathlib import Path

rng = random.Random(22)
OK = re.compile(r"^[A-ZÁÉÍÓÚÑ¿¡][a-záéíóúüñA-ZÁÉÍÓÚÑ ,;:¿?¡!.]+[.?!]$")
NO = re.compile(r"\b(vos|sos|tenés|querés|podés|sabés|carro|carros|celular|computadora|computador|ustedes|manejar|manejando|platicar|papas|jugo|"
                r"mierda|puta|puto|joder|coño|follar|matar|mató|muerto|muerta|suicid\w*|violar|violó|hitler|nazi|sexo|sexual|drogas?|dios|Boston|Tom|Mary)\b", re.I)
ACUTE = set("además jamás detrás atrás demás quizás inglés francés portugués holandés japonés danés irlandés escocés finlandés chinés interés después estrés "
            "través revés cortés país parís anís estás estés compás seáis".split())
U = "cero uno dos tres cuatro cinco seis siete ocho nueve diez once doce trece catorce quince dieciséis diecisiete dieciocho diecinueve veinte " \
    "veintiuno veintidós veintitrés veinticuatro veinticinco veintiséis veintisiete veintiocho veintinueve".split()
D = {3: "treinta", 4: "cuarenta", 5: "cincuenta", 6: "sesenta", 7: "setenta", 8: "ochenta", 9: "noventa"}


def num(n: int, fem: bool = False, short: bool = False) -> str:
    if n < 30:
        w = U[n]
    elif n < 100:
        w = D[n // 10] + (f" y {U[n % 10]}" if n % 10 else "")
    elif n < 200:
        w = "cien" if n == 100 else "ciento " + num(n - 100)
    elif n < 1000:
        c = {2: "doscientos", 3: "trescientos", 4: "cuatrocientos", 5: "quinientos", 6: "seiscientos", 7: "setecientos", 8: "ochocientos", 9: "novecientos"}[n // 100]
        w = c + (f" {num(n % 100)}" if n % 100 else "")
    else:
        w = ("mil" if n < 2000 else num(n // 1000) + " mil") + (f" {num(n % 1000)}" if n % 1000 else "")
    if fem:
        return re.sub(r"uno$", "una", w)
    if short:
        return re.sub(r"veintiuno$", "veintiún", re.sub(r"\buno$", "un", w))
    return w


NAMES = "Ana Lucía Marta Carmen Vicente Ángel Cecilia Beatriz Íñigo Nacho David Sergio Gonzalo Zoe Asunción Concha Javier Jorge Raquel Elena Patricia Félix Rocío " \
        "Lorenzo Graciela Esperanza Marcelo Alicia Hugo Mercedes Ignacio Fernández Martínez González Sánchez Pérez García López Rodríguez".split()
CITIES = "Zaragoza,Valencia,Barcelona,Cádiz,Murcia,Ciudad Real,Palencia,Cáceres,Ceuta,Badajoz,Albacete,Galicia,Santander,Ibiza,Madrid,Sevilla,Bilbao,Valladolid,Burgos,Teruel,Huesca,Gijón,Jerez,Vigo,Alicante,Granada,Lisboa,París,Venecia,Nueva York,Zúrich,Londres,Berlín".split(",")
DAYS = "lunes martes miércoles jueves viernes sábado domingo".split()
MONTHS = "enero febrero marzo abril mayo junio julio agosto septiembre octubre noviembre diciembre".split()
PARTS = ["de la mañana", "de la tarde", "de la noche"]
WHAT = "la cita con el dentista|la reunión con el equipo|la comida con {n}|el cumpleaños de {n}|la clase de inglés|la revisión del coche|la cena en el centro|el partido de baloncesto|la visita al médico|el concierto en la plaza".split("|")
TASKS = "sacar la basura|comprar cerveza y arroz|llamar a {n}|regar las plantas de la terraza|recoger los zapatos|hacer la cena|tomar la medicina|felicitar a {n}|cerrar las ventanas|pagar la luz|enviar el informe|comprar azúcar, cebollas y calabacín".split("|")
SKY = "sol|cielo despejado|nubes y claros|lluvia débil|tormenta por la tarde|niebla a primera hora|viento fuerte del noroeste|nieve en la sierra|cielo cubierto".split("|")
SHOPS = "la farmacia|la gasolinera|el supermercado|la panadería|el taller|la estación|el centro de salud|la cafetería".split("|")


def clock() -> str:
    h = rng.randint(1, 12)
    m = rng.choice(["", "", " y cuarto", " y media", " menos cuarto", " y diez", " y cinco", " menos diez", " y veinte", " menos veinte", " menos cinco", " y veinticinco"])
    return ("la una" if h == 1 else "las " + num(h)) + m


def name() -> str:
    return rng.choice(NAMES)


def fill(options: list[str]) -> str:
    return rng.choice(options).format(n=name())


def cap(s: str) -> str:
    return s[0].upper() + s[1:]


def cardo() -> str:
    mins, deg = rng.choice([2, 3, 5, 7, 10, 12, 15, 20, 25, 30, 40, 45, 50]), rng.randint(2, 39)
    day, part = rng.choice(DAYS), rng.choice(PARTS)
    a, b = rng.randint(3, 99), rng.randint(3, 99)
    return rng.choice([
        lambda: f"Vale, he puesto un temporizador de {num(mins, short=True)} minutos.",
        lambda: f"Te aviso dentro de {num(mins, short=True)} minutos.",
        lambda: f"Tu alarma sonará {rng.choice(['mañana', 'el ' + day])} a {clock()} {part}.",
        lambda: f"Hecho. Te despierto a {clock()}.",
        lambda: f"¿Quieres que borre la alarma de {clock()}?",
        lambda: f"Tienes {num(rng.randint(2, 9), fem=True)} llamadas perdidas. {cap('la última es')} de {name()}.",
        lambda: f"He encontrado {num(rng.randint(2, 5))} contactos que se llaman {name()}. ¿A cuál quieres llamar?",
        lambda: f"Llamando a {name()}.",
        lambda: f"¿Llamo a {name()} o a {name()}?",
        lambda: f"Mensaje para {name()}: {rng.choice(['llego tarde, nos vemos a ' + clock(), 'ya estoy en casa', 'gracias por todo', '¿a qué hora quedamos?', 'he salido hace cinco minutos', 'estoy buscando aparcamiento'])}. ¿Lo envío?",
        lambda: "Mensaje enviado.",
        lambda: f"{name()} dice: {rng.choice(['nos vemos en la plaza', 'no me esperes para cenar', 'ya he hecho la reserva', 'he llegado bien', '¿puedes comprar pan?'])}. ¿Quieres contestar?",
        lambda: f"{cap(rng.choice(['mañana', 'hoy', 'el ' + day]))} en {rng.choice(CITIES)} habrá {rng.choice(SKY)}, con una máxima de {num(deg, short=True)} grados y una mínima de {num(max(deg - rng.randint(4, 12), 0))}.",
        lambda: f"Ahora mismo hay {num(deg, short=True)} grados en {rng.choice(CITIES)}.",
        lambda: f"¿Necesitas paraguas? {rng.choice(['Sí, lloverá a partir de ' + clock() + '.', 'No, hoy no va a llover.'])}",
        lambda: f"Tu próxima cita es {fill(WHAT)}, el {day} a {clock()}.",
        lambda: f"El {day} {num(rng.randint(2, 28))} de {rng.choice(MONTHS)} tienes {fill(WHAT)}.",
        lambda: f"Te recordaré {fill(TASKS)} {rng.choice(['mañana', 'el ' + day, 'cada ' + day, 'todos los días'])} a {clock()}.",
        lambda: f"He añadido {rng.choice(['arroz', 'cerveza', 'azúcar', 'lechuga', 'cebollas', 'manzanas', 'zumo de naranja', 'aceite', 'cereales'])} a la lista de la compra.",
        lambda: f"{cap(num(a))} por {num(b)} son {num(a * b)}.",
        lambda: (lambda p, q: f"El {num(p)} por ciento de {num(q)} es {num(p * q // 100)}.")(rng.randint(5, 60), rng.choice([100, 200, 300, 500, 800, 1200])),
        lambda: f"Son {clock()} en {rng.choice(CITIES)}.",
        lambda: f"{cap(rng.choice(SHOPS))} más cercana está a {num(rng.randint(2, 15), short=True)} minutos andando. ¿Te llevo?".replace("El taller más cercana", "El taller más cercano").replace("El supermercado más cercana", "El supermercado más cercano").replace("El centro de salud más cercana", "El centro de salud más cercano"),
        lambda: f"Gira a la {rng.choice(['izquierda', 'derecha'])} en {num(rng.choice([50, 100, 200, 300, 500]))} metros y sigue recto hasta la rotonda.",
        lambda: rng.choice(["Hecho. La linterna está encendida.", "He apagado la linterna.", "He subido el volumen.", "He bajado el brillo.", "Bluetooth activado.", "Modo avión desactivado.", "He puesto el móvil en silencio."]),
        lambda: rng.choice(["Perdona, no te he entendido. ¿Me lo repites?", "No he oído nada. ¿Lo dices otra vez?", "¿Algo más?", "De nada.", "¿En qué te ayudo?", "Vale, lo dejo.", "Sí, dime.", "Claro.", "Enseguida."]),
        lambda: rng.choice(["No puedo cambiar ese ajuste, pero te he abierto la página.", "Para eso necesito Internet, y ahora no hay conexión.", "Necesito permiso para ver tus contactos. Te abro los ajustes.", "Desbloquea el teléfono y sigo con el mensaje.", "No tengo ningún número para ese contacto.", "Eso no lo sé hacer todavía."]),
        lambda: f"Suena {rng.choice(['Entre dos aguas, de Paco de Lucía', 'la lista de canciones de la cena', 'la radio', 'tu música favorita', 'Mediterráneo, de Joan Manuel Serrat'])}.",
    ])()


def main() -> None:
    pool = []
    for line in Path(sys.argv[1]).read_text(encoding="utf-8").splitlines():
        s = line.split("\t")[2].strip()
        if 18 <= len(s) <= 95 and OK.match(s) and not NO.search(s) and s.count(".") <= 1 and all(w in ACUTE for w in re.findall(r"\w+[^r\W][áéí]s\b", s.lower())):
            pool.append(s)
    pool = sorted(set(pool))
    rng.shuffle(pool)
    soft = [s for s in pool if re.search(r"[zZ]|[cC][eiéí]", s)]
    questions = [s for s in pool if s.endswith("?")]
    everyday, out, seen = iter(pool), [], set()
    soft_it, question_it = iter(soft), iter(questions)
    while len(out) < 9000:
        parts, target = [], rng.randint(95, 190)
        own = rng.random() < 0.45
        while sum(map(len, parts)) < target:
            r = rng.random()
            parts.append(cardo() if own else next(soft_it) if r < 0.55 else next(question_it) if r < 0.7 else next(everyday))
        s = " ".join(parts)
        if s not in seen and len(s) <= 260:
            seen.add(s)
            out.append(s)
    Path(sys.argv[2]).write_text("\n".join(out).replace("?.", "?") + "\n", encoding="utf-8")


if __name__ == "__main__":
    main()
