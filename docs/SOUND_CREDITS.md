# Equipment sound credits — 0.8.5.4

The audio pack uses **original procedurally synthesized effects**, generated specifically for OpenDataCenter from mathematical signals and seeded noise. No external recordings, samples, music or copyrighted game audio are used. The generated effects and generator are provided as part of this project; no third-party audio attribution is required. They are not real equipment field recordings. The historical candidates below are retained for possible future replacement and are **not shipped**.

## Generated assets

| Event | Duration | Synthesis |
|---|---:|---|
| rack.loop | 8 s | Filtered airflow noise, fan blade harmonics |
| rack.start | 2.10 s | Motor spin-up and power click |
| rack.stop | 1.80 s | Motor spin-down |
| rack.insert | 1.05 s | Rail friction and damped metal latch impulses |
| rack.remove | 1.10 s | Release latch and rail friction |
| transformer.loop | 8 s | 50/100 Hz electromagnetic hum and harmonics |
| transformer.start | 0.65 s | Contactor impulses and transient hum |
| transformer.stop | 0.65 s | Mechanical switch opening |
| grid.overload | 0.80 s | Breaker impacts and brief crackle |
| chiller.loop | 8 s | Compressor and fan motor noise |
| rack.manifold | 8 s | Circulation motor and filtered flow noise |

Source: [tools/generate_audio.py](../tools/generate_audio.py). Each asset is generated from a fixed PRNG seed, normalized, encoded with libvorbis quality 4 at 44,100 Hz mono and checked after decoding. Continuous loops have 0.55 s overlap crossfades; one-shots have shaped attack/release. Regeneration can yield different encoded bytes depending on FFmpeg/libvorbis version. The JAR and committed resources are verified separately. Manual listening and in-game balance are still pending.

---

## Historical candidate recordings, not shipped

No binaries from the following candidate recordings are bundled. These are candidate source recordings with licenses checked on the original pages, not an assertion that the recordings have been listened to or processed. The original Freesound downloads require login. The development environment could not access the audio binaries. Do not publish these as final credits until the exact clips and processing have been verified.

| Planned event | Original recording | Author | License | Source | Processing |
|---|---|---|---|---|---|
| rack.loop | Computer Idling (looping) | RealSquink | CC0 1.0 | https://freesound.org/people/RealSquink/sounds/851293/ | Pending |
| rack.loop (alternative) | Server Room | Jdogb19 | CC0 1.0 | https://freesound.org/people/Jdogb19/sounds/674115/ | Pending |
| rack.loop (alternative) | Computer 2 (Ventilation) | Joseph SARDIN | CC0 1.0 | https://bigsoundbank.com/computer-2-ventilation-s0126.html | Pending |
| rack.start, rack.stop | Modern computer starting up/down & fan noise | AyaDrevis | CC0 1.0 | https://freesound.org/people/AyaDrevis/sounds/865749/ | Pending split, trim and mono conversion |
| rack.start (alternative) | NAS, starting | Joseph SARDIN | CC0 1.0 | https://bigsoundbank.com/nas-starting-s1622.html | Pending |
| rack.insert, rack.remove | Steel Drawer Open & Close | The_Isot_is_Back | CC0 1.0 | https://freesound.org/people/The_Isot_is_Back/sounds/643502/ | Pending split and trim |

CC0 license: https://creativecommons.org/publicdomain/zero/1.0/

Record the actual source URL, author, license, selected section, edits and final file hashes before bundling audio assets.

## Transformer and grid candidates (not shipped)

| Planned event | Original recording | Author | License | Source | Processing |
|---|---|---|---|---|---|
| transformer.loop | Electric transformer #4 (real high-voltage transformer, mono) | Joseph SARDIN | CC0 | https://bigsoundbank.com/electric-transformer-4-s2437.html | Pending trim, crossfade loop, level normalization |
| transformer.loop (alternative) | Electric transformer #3 (small transformer) | Joseph SARDIN | CC0 | https://bigsoundbank.com/tansfo-electrique-s0467.html | Pending |
| transformer.start | Power Switch On | cookies+policy | CC0 1.0 | https://freesound.org/people/cookies%2Bpolicy/sounds/556627/ | Pending |
| transformer.stop | Power Switch Off | cookies+policy | CC0 1.0 | https://freesound.org/people/cookies%2Bpolicy/sounds/556626/ | Pending |
| grid.overload | Circuit Breaker.wav (six mechanical breaker actuations) | DCElliott | CC BY 3.0 | https://freesound.org/people/DCElliott/sounds/381446/ | Pending selection of one actuation, trim and level normalization |

CC BY 3.0: https://creativecommons.org/licenses/by/3.0/ . If used, credit DCElliott, link the original and the license, and describe all changes. The BigSoundBank recording is an actual high-voltage transformer according to its author, not the synthesized neon effects. These are source-page verified candidates only; the working environment could not resolve the audio host, and no files were processed or auditioned.

## Cooling candidates (not shipped)

| Planned event | Original recording | Author | License | Source | Processing |
|---|---|---|---|---|---|
| chiller.loop | Air/water heat pump, front | Joseph SARDIN | CC0 | https://bigsoundbank.com/air-water-heat-pump-front-s1232.html | Pending audition, trim, loop crossfade, normalization |
| chiller.loop (alternative) | Refrigeration unit | Joseph SARDIN & Axeline T. | CC0 | https://bigsoundbank.com/refrigeration-unit-s3597.html | Pending mono conversion, audition and loop |
| rack.manifold | Electric pump | Joseph SARDIN | CC0 | https://bigsoundbank.com/electric-pump-s0709.html | Pending audition of steady motor section and loop |
| rack.manifold (alternative) | Aquatherm Hydronic HVAC System | TheHarmonicRainbow | CC0 1.0 | https://freesound.org/people/TheHarmonicRainbow/sounds/835408/ | Pending isolation of circulator pump hum, mono conversion, loop |

Source pages confirm licenses. No recordings have been auditioned or processed. Direct access to BigSoundBank from the execution environment failed at DNS resolution. The Freesound original requires login. No source binary is bundled. Avoid using the alternative HVAC recording if the circulator cannot be isolated from unrelated heater/fan sounds.
