#!/usr/bin/env python3
"""Original synthetic industrial Foley; no external samples.
Python 3 + FFmpeg with libvorbis are only needed to regenerate assets."""
import argparse
import array
import json
import math
import random
import shutil
import subprocess
import sys
import tempfile
import wave
from pathlib import Path

RATE = 44100
TAU = 2 * math.pi
ASSETS = Path(__file__).resolve().parents[1] / 'src/main/resources/assets/odc'
EVENTS = {
    'rack.loop': (8, 11, .13, True),
    'rack.start': (2.1, 12, .12, False),
    'rack.stop': (1.8, 13, .11, False),
    'rack.insert': (1.05, 14, .14, False),
    'rack.remove': (1.1, 15, .14, False),
    'transformer.loop': (8, 21, .14, True),
    'transformer.start': (.65, 22, .15, False),
    'transformer.stop': (.65, 23, .15, False),
    'grid.overload': (.8, 24, .17, False),
    'chiller.loop': (8, 31, .14, True),
    'rack.manifold': (8, 32, .13, True),
}

class Noise:
    def __init__(self, seed):
        self.rng = random.Random(seed)
        self.low = self.mid = self.high = self.slow = 0.0
    def next(self):
        x = self.rng.uniform(-1, 1)
        self.low += .014 * (x-self.low)
        self.mid += .11 * (x-self.mid)
        self.high += .49 * (x-self.high)
        self.slow += .0008 * (x-self.slow)
        return self.low*4, (self.mid-self.low)*2.5, (self.high-self.mid)*1.6, self.slow*12

def smooth(x):
    x = max(0., min(1., x))
    return x*x*(3-2*x)

def impact(t, at, low, sharp, noise):
    d = t-at
    if d < 0: return 0.
    attack = min(1., d/.0018)
    ring = sum(a*math.sin(TAU*f*d)*math.exp(-d*k)
               for a,f,k in ((.50,low,31),(.28,low*2.39,46),(.12,low*5.12,71)))
    return attack*(ring + sharp*noise*math.exp(-d*85))

def synth(event, duration, seed, target_rms, loop):
    length = round(duration*RATE)
    fade = round(.55*RATE) if loop else 0
    noise = Noise(seed)
    samples = array.array('f')
    phase = 0.
    for i in range(length+fade):
        t = i/RATE
        lo, mid, hi, slow = noise.next()
        if event.startswith('rack.') and event.split('.')[1] in ('loop','start','stop'):
            if event == 'rack.start': speed = .20+.80*smooth((t-.05)/1.50)
            elif event == 'rack.stop': speed = .18+.82*(1-smooth(t/1.53))
            else: speed = 1.
            phase += TAU*116*speed/RATE
            blade = (.07*math.sin(phase)+.035*math.sin(2*phase+.3)
                     +.027*math.sin(3.13*phase)+.025*math.sin(1.47*phase+1.2))
            x = speed**1.25*(.29*lo+.66*mid+.48*hi+blade)*(1+.09*slow)
            if event=='rack.start': x += .25*impact(t,.045,290,.8,hi)
            if event=='rack.stop': x *= 1-smooth((t-1.42)/.34)
        elif event=='transformer.loop':
            a = TAU*100*t
            x = (.30*math.sin(a)+.11*math.sin(2*a+.5)+.055*math.sin(3*a+.9)
                 +.035*math.sin(TAU*50*t+.3)+.025*math.sin(5*a))*(1+.035*slow)
            x += .17*lo+.08*mid+.012*hi
        elif event=='chiller.loop':
            a = TAU*91*t
            x = (.13*math.sin(a)+.055*math.sin(2*a+.5)+.045*math.sin(TAU*47*t)
                 +.025*math.sin(TAU*183.5*t+.3)+.41*lo+.52*mid+.20*hi)*(1+.12*slow)
        elif event=='rack.manifold':
            a = TAU*142*t
            x = (.16*math.sin(a)+.065*math.sin(2*a+.5)+.04*math.sin(TAU*193*t)
                 +.15*lo+.40*mid+.10*hi)*(1+.15*slow)
        elif event in ('rack.insert','rack.remove'):
            if event=='rack.insert':
                slide = smooth((t-.08)/.10)*(1-smooth((t-.69)/.13))
                x = .32*slide*(.65*mid+.85*hi)*(1+.3*math.sin(TAU*29*t))
                x += .48*impact(t,.09,375,.7,hi)+.72*impact(t,.81,242,.85,hi)+.26*impact(t,.89,685,.8,hi)
            else:
                slide = smooth((t-.19)/.11)*(1-smooth((t-.91)/.11))
                x = .30*slide*(.8*mid+.8*hi)*(1+.25*math.sin(TAU*23*t))
                x += .65*impact(t,.07,510,1.1,hi)+.38*impact(t,.16,280,.7,hi)+.26*impact(t,.91,380,.7,hi)
        elif event in ('transformer.start','transformer.stop'):
            if event=='transformer.start':
                x = .95*impact(t,.08,207,.9,hi)+.36*impact(t,.135,580,.65,hi)
                x += .12*math.sin(TAU*100*t)*smooth((t-.08)/.025)*math.exp(-max(0,t-.08)*10)
            else:
                x = .85*impact(t,.06,310,1.1,hi)+.43*impact(t,.112,710,.9,hi)+.15*impact(t,.18,225,.7,hi)
        elif event=='grid.overload':
            x = 1.0*impact(t,.06,174,1.5,hi)+.60*impact(t,.105,410,1.2,hi)+.32*impact(t,.16,640,.8,hi)
            x += .26*(hi+mid)*smooth((t-.065)/.005)*(1-smooth((t-.095)/.045))
        else: raise ValueError(event)
        if not loop:
            x *= smooth(t/.015)*(1-smooth((t-duration+.075)/.075))
        samples.append(x)
    if loop:
        # Overlap the end with the beginning; the seam is the consecutive
        # original samples fade-1 and fade, not two unrelated endpoints.
        body = samples[fade:length]
        for i in range(fade):
            w = .5-.5*math.cos(math.pi*i/(fade-1))
            body.append((1-w)*samples[length+i]+w*samples[i])
        samples = body
    assert len(samples)==length
    if loop:
        mean = sum(samples)/len(samples)
        samples = array.array('f',(x-mean for x in samples))
    rms = math.sqrt(sum(x*x for x in samples)/len(samples))
    peak = max(abs(x) for x in samples)
    gain = min(target_rms/max(rms,1e-9),.80/max(peak,1e-9))
    pcm = array.array('h',(round(x*gain*32767) for x in samples))
    if sys.byteorder!='little': pcm.byteswap()
    return pcm

def filename(root,event):
    return root/'sounds'/('/'.join(event.split('.'))+'.ogg')

def generate(root):
    if not shutil.which('ffmpeg') or not shutil.which('ffprobe'):
        raise SystemExit('FFmpeg and ffprobe are required to regenerate the audio pack.')
    with tempfile.TemporaryDirectory() as tmp:
        wav=Path(tmp)/'input.wav'
        for event,params in EVENTS.items():
            dest=filename(root,event);dest.parent.mkdir(parents=True,exist_ok=True)
            pcm=synth(event,*params)
            with wave.open(str(wav),'wb') as out:
                out.setnchannels(1);out.setsampwidth(2);out.setframerate(RATE);out.writeframes(pcm.tobytes())
            subprocess.run(['ffmpeg','-nostdin','-v','error','-y','-i',str(wav),'-map_metadata','-1','-c:a','libvorbis','-q:a','4',str(dest)],check=True)
            print(event, dest.stat().st_size, 'bytes', flush=True)
    validate(root)

def validate(root):
    for event,(duration,seed,target_rms,loop) in EVENTS.items():
        p=filename(root,event)
        info=json.loads(subprocess.check_output(['ffprobe','-v','error','-show_streams','-of','json',str(p)]))['streams']
        assert len(info)==1 and info[0]['codec_name']=='vorbis' and info[0]['channels']==1 and int(info[0]['sample_rate'])==RATE,event
        assert abs(float(info[0]['duration'])-duration)<.035,event
        raw=subprocess.check_output(['ffmpeg','-nostdin','-v','error','-i',str(p),'-f','s16le','-acodec','pcm_s16le','-'])
        data=array.array('h');data.frombytes(raw)
        if sys.byteorder!='little':data.byteswap()
        rms=math.sqrt(sum(x*x for x in data)/len(data))/32768
        peak=max(abs(x) for x in data)/32768
        assert .015<rms<.25 and peak<.97,(event,rms,peak)
        if loop:
            step=abs(data[-1]-data[0])/32768
            assert step<.14,(event,step)
        print(f'PASS {event}: {duration:.2f}s mono Vorbis, RMS {20*math.log10(rms):.1f} dBFS, peak {20*math.log10(peak):.1f} dBFS',flush=True)

if __name__=='__main__':
    p=argparse.ArgumentParser(description=__doc__);p.add_argument('--root',type=Path,default=ASSETS);p.add_argument('--validate-only',action='store_true');args=p.parse_args()
    (validate if args.validate_only else generate)(args.root)
