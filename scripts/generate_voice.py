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
    "voice_dhikr_complete": "تقبل الله منك يا حنان، أكملت أذكارك",
    "voice_before_fajr": "يا حنان، اقترب وقت الفجر، استعدي للصلاة، الصلاة خير من النوم",
    "voice_before_dhuhr": "يا حنان، اقترب وقت الظهر، اتركي ما بيدك واستعدي للصلاة",
    "voice_before_asr": "يا حنان، اقترب وقت العصر، حافظي على صلاتك بارك الله فيك",
    "voice_before_maghrib": "يا حنان، اقترب وقت المغرب، استعدي لصلاة المغرب",
    "voice_before_isha": "يا حنان، اقترب وقت العشاء، لا تنامي قبل أن تصلي العشاء",
    "voice_sunrise": "يا حنان، قبل طلوع الشمس وقت ذكر عظيم، سبحي وهللي واذكري الله حتى تطلع الشمس",
    "voice_morning": "صباحك نور يا حنان، لا تنسي أذكار الصباح",
    "voice_evening": "مساءك نور يا حنان، لا تنسي أذكار المساء",
    "voice_hourly_0": "سبحان الله وبحمده يا حنان",
    "voice_hourly_1": "لا إله إلا الله، جددي إيمانك يا حنان",
    "voice_hourly_2": "استغفري الله يا حنان، فالاستغفار راحة للقلب",
    "voice_hourly_3": "صلي على النبي يا حنان، اللهم صل وسلم على محمد",
}


async def main():
    OUTPUT_DIR.mkdir(parents=True, exist_ok=True)
    for filename, phrase in PHRASES.items():
        speech = edge_tts.Communicate(phrase, VOICE)
        await speech.save(str(OUTPUT_DIR / f"{filename}.mp3"))


if __name__ == "__main__":
    asyncio.run(main())
