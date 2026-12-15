"""Render the five bundled Russian tracks offline. Requires Piper TTS 1.9.1 + FFmpeg."""
import json
import re
import sys
import wave
import subprocess
from pathlib import Path
import numpy as np
from piper_tts import PiperVoice, SynthesisConfig

# Spoken forms and lexical stress are specific to these five texts.
READ_AS = {
    'В 1832 году': 'В тысяча восемьсот тридцать втором году́',
    '11 сентября 1834 года': 'одиннадцатого сентября тысяча восемьсот тридцать четвёртого года',
    '1812 года': 'тысяча восемьсот двенадцатого года',
    'Воскресное утро 29 сентября 1907 года.':
        'Воскресное утро. Двадцать девятое сентября тысяча девятьсот седьмого года.',
    'в 2005 году': 'в две тысячи пятом году́',
    '1782 года': 'тысяча семьсот восемьдесят второго года',
    'В 1858 году': 'В тысяча восемьсот пятьдесят восьмом году́',
    '1859 года': 'тысяча восемьсот пятьдесят девятого года',
    'Огюст Монферран': 'Огю́ст Монферра́н',
    'были полки': 'были полки́',
    'На другом берегу': 'На другом берегу́',
    'два числа': 'два числа́',
    'на дыбы': 'на дыбы́',
    'Петру Первому': 'Петру́ Первому',
    'Этьен Морис Фальконе': 'Этье́н Мори́с Фальконэ́',
    'отлита': 'отлита́',
    'Петра Первого': 'Петра́ Первого',
    'указана дата': 'ука́зана дата',
    'Огромную конную статую': 'Огромную ко́нную ста́тую',
    'Клодт': 'Клот',
    'баржа': 'ба́ржа',
    'под Выборгом': 'под Вы́боргом',
    'Петербуржцы': 'Петербу́ржцы',
    'перед вами': 'пе́ред ва́ми',
    'У входа в Александровский сад посмотрите под ноги.': 'У входа в Александровский сад, посмотри́те под но́ги.',
    'под передними копытами': 'под пе́редними копы́тами',
    'Из бронзы.': 'Из бро́нзы.',
    'между ними': 'ме́жду ни́ми',
    'посмотрите': 'посмотри́те',
    'Посмотрите': 'Посмотри́те',
    'трогается': 'тро́гается',
    'тысяча': 'ты́сяча',
    'монолита': 'моноли́та',
    'в сторону Невы': 'в сторону Невы́',
    'Первому благодарная': 'Первому, благода́рная',
    'Теперь': 'Тепе́рь',
}
def spoken(text):
    for word, phrase in READ_AS.items():
        text=text.replace(word,phrase)
    assert not re.search(r'\d',text),text
    return text

def record(voice,story,folder):
    rate=voice.config.sample_rate
    def silence(sec):
        return np.zeros(round(rate*sec),dtype=np.float32)
    audio=[silence(.36)]
    for paragraph in story['paragraphs']:
        phrases=re.split(r'(?<=[.?!])\s+',spoken(paragraph))
        for i,line in enumerate(phrases):
            pace=1.24 if len(line)<55 or line.endswith('?') else 1.20
            config=SynthesisConfig(length_scale=pace,noise_scale=.55,noise_w_scale=.39)
            clips=[chunk.audio_float_array for chunk in voice.synthesize(line,config)]
            assert clips,line
            samples=np.concatenate(clips)
            edges=np.flatnonzero(abs(samples)>.003)
            assert len(edges)>rate*.07,line
            samples=samples[max(0,edges[0]-int(.085*rate)):edges[-1]+int(.10*rate)]
            assert np.isfinite(samples).all()
            # Preserve natural sentence-level dynamics. Avoid clicks at edits.
            n=int(rate*.012)
            samples[:n]*=np.linspace(0,1,n)
            samples[-n:]*=np.linspace(1,0,n)
            audio.append(samples)
            pause=.71 if i==len(phrases)-1 else (.59 if line.endswith('?') else .38)
            audio.append(silence(pause))
    pcm=np.concatenate(audio)
    source=folder/(story['id']+'.wav')
    with wave.open(str(source),'wb') as file:
        file.setparams((1,2,rate,0,'NONE','not compressed'))
        file.writeframes(np.int16(np.clip(pcm,-1,1)*31000).tobytes())
    dest=folder/('story_'+story['id']+'.m4a')
    tempo=max(.88,min(.96,len(pcm)/rate/61.0))
    subprocess.run(['ffmpeg','-hide_banner','-loglevel','error','-y','-i',str(source),
        '-af',f'highpass=f=65,atempo={tempo:.4f},loudnorm=I=-17:TP=-2:LRA=8','-ar','24000','-ac','1',
        '-c:a','aac','-b:a','80k','-movflags','+faststart',
        '-metadata','title='+story['title'],'-metadata','artist=Городские истории',
        '-metadata','comment=Синтез речи • Piper • Дмитрий',str(dest)],check=True)
    print(story['id'],round(len(pcm)/rate/tempo,1),dest.stat().st_size,flush=True)

if __name__=='__main__':
    out=Path(sys.argv[2])
    out.mkdir(exist_ok=True,parents=True)
    engine=PiperVoice.load(sys.argv[1])
    stories=json.loads(Path('app/src/main/assets/stories.json').read_text(encoding='utf-8'))
    for story in stories:
        record(engine,story,out)
