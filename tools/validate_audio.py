#!/usr/bin/env python3
"""Fail on missing or invalid audio, including resources in the final JAR."""
import argparse
import json
import struct
import zipfile
from pathlib import Path
from generate_audio import EVENTS, ASSETS, RATE

def validate(read):
    definitions=json.loads(read('sounds.json').decode('utf-8'))
    assert set(definitions)==set(EVENTS),'Sound event coverage'
    for event in EVENTS:
        name=event.replace('.','/')
        entries=definitions[event]['sounds']
        assert len(entries)==1 and entries[0]['name']=='odc:'+name,event
        b=read('sounds/'+name+'.ogg')
        assert len(b)>1000 and b[:4]==b'OggS',event+' missing Ogg data'
        start=27+b[26]
        assert b[start:start+7]==b'\x01vorbis',event+' not Vorbis'
        assert b[start+11]==1 and struct.unpack_from('<I',b,start+12)[0]==RATE,event+' must be mono 44.1 kHz'
    print(f'PASS: {len(EVENTS)} registered mono Vorbis equipment assets')

if __name__=='__main__':
    p=argparse.ArgumentParser();p.add_argument('--jar',type=Path);args=p.parse_args()
    if args.jar:
        with zipfile.ZipFile(args.jar) as z:
            assert z.testzip() is None,'Corrupt JAR'
            validate(lambda p:z.read('assets/odc/'+p))
    else:
        validate(lambda p:(ASSETS/p).read_bytes())
