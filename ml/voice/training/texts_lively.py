"""What Cardo says, said with life: exclamations, jokes, doubts and good news. The lines go after the ones of texts_es.py, in the same file.

    python training/texts_lively.py >> <work folder>/texts.txt
"""
import random
import re

import texts_es as t

rng, t.rng = random.Random(7), random.Random(8)
OPEN = ["¡Listo!", "¡Vale!", "¡Claro!", "¡Hecho!", "¡Genial!", "¡Anda!", "¡Qué bien!", "¡Perfecto!", "¡Buenas noticias!", "¡Buenos días!", "¡Hola!", "Vaya...", "Mmm...",
        "A ver...", "Pues mira,", "Ay, perdona.", "Uf...", "Bueno,"]
OWN = [
    "¡Mañana sale el sol en {c}! Llegaremos a {d} grados.",
    "¡Qué frío! Ahora mismo hay solo {d} grados en {c}.",
    "Coge el paraguas, que hoy llueve en {c}.",
    "¡Feliz cumpleaños, {n}! Espero que tengas un día precioso.",
    "¡Enhorabuena! Has terminado todas las tareas de hoy.",
    "Vaya, no encuentro a {n} en tus contactos. ¿Me dices su número?",
    "Lo siento, eso no lo sé hacer todavía. ¿Quieres que lo busque en internet?",
    "¿Qué hace un pez cuando no tiene trabajo? ¡Nada!",
    "¿Qué hace una abeja en el gimnasio? ¡Zumba!",
    "¿Qué le dice un techo a otro? ¡Techo de menos!",
    "¿De verdad quieres borrar todas las alarmas? ¡Luego no me eches la culpa si te quedas dormido!",
    "¡Date prisa! Tu cita con {n} empieza dentro de {m} minutos.",
    "No te preocupes, yo te aviso cuando quede poco.",
    "¡Qué buena elección! Te pongo la canción ahora mismo.",
    "Tranquilo, tienes tiempo de sobra. El tren sale dentro de {m} minutos.",
    "{n} te ha escrito. Dice que ya está llegando. ¿Le contesto algo?",
    "¡Han pasado los {m} minutos! Ya puedes sacar la pizza del horno.",
    "Me alegro mucho de oírte. ¿Qué hacemos hoy?",
    "¿Seguro? Es la tercera vez que cambias la cita con {n}.",
    "Oye, te queda muy poca batería. ¿Activo el ahorro?",
    "¡Buenas noches! Te despierto a las siete. Que descanses.",
    "Son las doce de la noche. ¡Feliz año nuevo!",
    "Pues no lo sé, la verdad. ¿Lo buscamos juntos?",
    "¡Ay, casi se me olvida! Hoy es el cumpleaños de {n}.",
    "¿Me lo repites? Había mucho ruido y no te he oído bien.",
    "Ha salido cruz. ¡Has ganado!",
    "Gracias a ti. ¡Para eso estoy!",
]


def one() -> str:
    if rng.random() < 0.45:
        return rng.choice(OWN).format(c=rng.choice(t.CITIES), n=rng.choice(t.NAMES), d=t.num(rng.randint(2, 38), short=True),
                                      m=t.num(rng.choice([5, 10, 15, 20, 25, 30, 45]), short=True))
    s = t.cardo()
    if rng.random() < 0.6:
        if s.startswith(("Vale", "Hecho")):
            s = t.cap(s.split(" ", 1)[1])
        s = f"{rng.choice(OPEN)} {s}"
    return re.sub(r"^(Pues mira|Bueno), ([A-ZÁÉÍÓÚ])(?=[a-záéíóú]+ )", lambda m: f"{m[1]}, {m[2].lower()}", s)


lines = {}
while len(lines) < 4500:
    line = " ".join(one() for _ in range(rng.choice([1, 2, 2, 3])))
    if 30 < len(line) < 210:
        lines[line] = None
print("\n".join(lines))
