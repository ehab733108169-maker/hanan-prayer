import asyncio
from pathlib import Path

import edge_tts


VOICE = "ar-SA-ZariyahNeural"
OUTPUT_DIR = Path(__file__).resolve().parents[1] / "app" / "src" / "main" / "res" / "raw"
PHRASES = {
    "voice_greeting": "السلام عليكم يا حنان",
    "voice_fajr": "يا حنان، حان الآن وقت صلاة الفجر",
    "voice_dhuhr": "يا حنان، حان الآن وقت صلاة الظهر",
    "voice_asr": "يا حنان، حان الآن وقت صلاة العصر",
    "voice_maghrib": "يا حنان، حان الآن وقت صلاة المغرب",
    "voice_isha": "يا حنان، حان الآن وقت صلاة العشاء",
}


async def main():
    OUTPUT_DIR.mkdir(parents=True, exist_ok=True)
    for filename, phrase in PHRASES.items():
        speech = edge_tts.Communicate(phrase, VOICE)
        await speech.save(str(OUTPUT_DIR / f"{filename}.mp3"))


if __name__ == "__main__":
    asyncio.run(main())
