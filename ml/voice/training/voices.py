"""Makes the voices from a written description, so they do not belong to anybody. Four takes of each, to choose by ear.

    python voices.py <folder of Qwen3-TTS 1.7B VoiceDesign> <work folder>/takes

The chosen take goes to <work folder>/voices/<name>.wav, with the text it says in <name>.txt.
"""
import sys
from pathlib import Path

import soundfile as sf
import torch
from qwen_tts import Qwen3TTSModel

ES = ("Hola, soy Cardo. Mañana en Zaragoza hará sol, con una máxima de treinta y un grados. Tienes cita con el dentista el jueves a las cinco y "
      "diez. ¿Quieres que te avise un poco antes?")
EN = ("Hi, I'm Cardo. Tomorrow in Seville it will be sunny, with a high of eighty eight degrees. You have a dentist appointment on Thursday at "
      "ten past five. Do you want me to remind you a little earlier?")
ES_END = ("Habla como en una conversación tranquila, con entonación natural y variada, nada de locución publicitaria. "
          "Grabación de estudio limpia y seca.")
EN_END = "talks as in a relaxed conversation, with natural and varied intonation, never like an announcer or an audiobook. Clean, dry studio recording."
VOICES = {
    "es-woman": ("Spanish", ES, "Mujer española de unos treinta años, nacida en Madrid, con acento castellano de España y distinción clara entre la zeta "
                                "y la ese. Voz cálida, serena y cercana, de tono medio. " + ES_END),
    "es-man": ("Spanish", ES, "Hombre español de unos treinta y cinco años, nacido en Madrid, con acento castellano de España y distinción clara entre "
                              "la zeta y la ese. Voz grave suave, amable y segura. " + ES_END),
    "en-woman": ("English", EN, "A woman in her early thirties with a neutral American accent. Warm, calm and friendly voice of medium pitch. She " + EN_END),
    "en-man": ("English", EN, "A man in his mid thirties with a neutral American accent. Soft, low, kind and confident voice. He " + EN_END),
}

if __name__ == "__main__":
    model = Qwen3TTSModel.from_pretrained(sys.argv[1], device_map="cuda:0", dtype=torch.bfloat16, attn_implementation="sdpa")
    out = Path(sys.argv[2])
    out.mkdir(parents=True, exist_ok=True)
    for take in range(1, 5):
        for name, (language, text, description) in VOICES.items():
            torch.manual_seed(take)
            audio, rate = model.generate_voice_design(text=text, language=language, instruct=description, max_new_tokens=400)
            sf.write(out / f"{name}{take}.wav", audio[0], rate, subtype="PCM_16")
