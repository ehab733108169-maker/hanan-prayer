import asyncio
from pathlib import Path

import edge_tts


VOICE = "ar-SA-ZariyahNeural"
OUTPUT_DIR = Path(__file__).resolve().parents[1] / "app" / "src" / "main" / "res" / "raw"
PHRASES = {
    "voice_fajr": "يا حنان حياتي حان الآن موعد صلاة الفجر",
    "voice_dhuhr": "يا حنان حياتي حان الآن موعد صلاة الظهر",
    "voice_asr": "يا حنان حياتي حان الآن موعد صلاة العصر",
    "voice_maghrib": "يا حنان حياتي حان الآن موعد صلاة المغرب",
    "voice_isha": "يا حنان حياتي حان الآن موعد صلاة العشاء",
    "voice_dhikr_complete": "تقبل الله منك يا حنان، أكملت أذكارك",
    "voice_morning": "يا حنان حياتي حان وقت أذكار الصباح",
    "voice_evening": "يا حنان حياتي حان وقت أذكار المساء",
    "voice_sunrise": "يا حنان حياتي حان وقت أذكار قبل الشروق",
    "voice_sunset": "يا حنان حياتي حان وقت أذكار قبل الغروب",
    "voice_night": "يا حنان حياتي حان وقت قيام الليل",
    "voice_sleep": "يا حنان حياتي حان وقت أذكار النوم",
    "voice_before_fajr": "يا حنان حياتي اقترب وقت الفجر، استعدي للصلاة، الصلاة خير من النوم",
    "voice_before_dhuhr": "يا حنان حياتي اقترب وقت الظهر، اتركي ما بيدك واستعدي للصلاة",
    "voice_before_asr": "يا حنان حياتي اقترب وقت العصر، حافظي على صلاتك بارك الله فيك",
    "voice_before_maghrib": "يا حنان حياتي اقترب وقت المغرب، استعدي لصلاة المغرب",
    "voice_before_isha": "يا حنان حياتي اقترب وقت العشاء، لا تنامي قبل أن تصلي العشاء",
    "voice_hourly_0": "يا حنان حياتي سبحان الله وبحمده",
    "voice_hourly_1": "يا حنان حياتي لا إله إلا الله، جددي إيمانك",
    "voice_hourly_2": "يا حنان حياتي استغفري الله، فالاستغفار راحة للقلب",
    "voice_hourly_3": "يا حنان حياتي صلي على النبي، اللهم صل وسلم على محمد",
}


async def main():
    OUTPUT_DIR.mkdir(parents=True, exist_ok=True)
    for filename, phrase in PHRASES.items():
        speech = edge_tts.Communicate(phrase, VOICE)
        await speech.save(str(OUTPUT_DIR / f"{filename}.mp3"))


if __name__ == "__main__":
    asyncio.run(main())
