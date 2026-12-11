"""Eight variations with independent harmony, melody, orchestration, and rhythm."""

from engine import Score

# Each tuple describes a tonic, mode, rhythmic treatment, instrumentation, melody and harmonic motion.
# Diatonic tones use scale degrees above the bass's home octave.
pieces = [
    dict(name="neon", title="Neon Underpass", tempo=112, tonic=45, minor=True, style="synth",
        voices=(89,38,81,10), progression=(0,5,2,6,3,5,6,0),
        melody=((4,7,8),(9,7,5),(7,9,11),(10,8,6),(8,7,3),(5,7,9),(8,6,4),(7,4,0))),
    dict(name="paper",title="Folded Letters",tempo=81,tonic=41,minor=False,style="piano",
        voices=(0,0,0,0),progression=(0,2,5,3,1,4,0,0),
        melody=((4,7,9),(8,7,6),(5,7,8),(7,5,3),(6,4,1),(4,6,8),(7,4,2),(2,1,0))),
    dict(name="drift",title="Cloud Reflection",tempo=74,tonic=38,minor=False,style="pad",
        voices=(89,88,99,98),progression=(3,0,1,5,3,2,4,0),
        melody=((7,9,10),(8,7,4),(3,5,8),(9,7,5),(5,7,10),(9,8,6),(8,6,4),(7,4,0))),
    dict(name="coast",title="Avenida Azul",tempo=109,tonic=43,minor=False,style="bossa",
        voices=(24,32,73,4),progression=(0,5,1,4,2,5,4,0),
        melody=((2,4,6),(7,5,4),(3,5,6),(8,6,4),(6,8,9),(9,7,5),(8,6,4),(4,2,0))),
    dict(name="glass",title="Strings In Rain",tempo=92,tonic=42,minor=True,style="acoustic",
        voices=(25,24,24,11),progression=(0,2,6,3,5,3,6,0),
        melody=((7,6,4),(6,8,9),(8,6,4),(5,3,1),(5,7,9),(8,7,5),(6,8,6),(7,4,0))),
    dict(name="prism",title="Prism Steps",tempo=126,tonic=41,minor=True,style="dance",
        voices=(50,39,80,87),progression=(0,6,5,2,3,5,6,0),
        melody=((7,4,7),(8,6,8),(9,5,9),(11,9,7),(8,5,3),(9,7,5),(8,6,4),(4,2,0))),
    dict(name="spring",title="April Platform",tempo=134,tonic=38,minor=False,style="indie",
        voices=(26,33,27,0),progression=(3,4,0,5,1,3,4,0),
        melody=((5,7,10),(8,6,4),(4,7,9),(9,7,5),(5,6,8),(7,5,3),(8,6,4),(4,2,0))),
    dict(name="orbit",title="Velvet Orbit",tempo=87,tonic=44,minor=True,style="soul",
        voices=(5,36,66,27),progression=(3,1,0,5,3,6,0,0),
        melody=((3,5,7),(8,6,3),(7,4,2),(5,7,9),(8,7,5),(6,8,6),(7,4,2),(4,2,0))),
]
patterns = {
    "synth":[(.0,.8),(1.5,.49),(2.5,1.13)],"piano":[(.0,1.44),(1.75,.73),(2.75,1.10)],
    "pad":[(.0,2.10),(2.5,.70),(3.32,.63)],"bossa":[(.5,.60),(1.64,.57),(2.55,1.17)],
    "acoustic":[(.0,1.14),(1.5,.92),(2.75,1.12)],"dance":[(.5,.4),(1.5,.42),(2.75,.90)],
    "indie":[(.0,.82),(1.0,1.12),(2.75,.92)],"soul":[(.62,.75),(1.62,.53),(2.58,1.18)],
}
def make(piece):
    name=piece["name"];genre=piece["style"];seed=sum(map(ord,name))
    s=Score(piece["tempo"],seed);key=piece["tonic"]
    scale=[0,2,3,5,7,8,10] if piece["minor"] else [0,2,4,5,7,9,11]
    def n(degree):return key+scale[degree%7]+12*(degree//7)
    drums=genre not in ("piano","pad","acoustic")
    voice=piece["voices"];room=60 if genre=="pad" else 29
    for ch,pan,vol,verb,chorus in [(0,40,90,room,14),(1,63,100,9,0),(2,70,91,room,11),(3,85,71,room+6,9)]:
        s.channel(ch,voice[ch],pan,vol,verb,chorus)
    s.channel(9,0,64,88,19,bank=128)
    for i in range(16):
        bar=i*4; deg=piece["progression"][i%8];bass=n(deg)
        while bass>=49:bass-=12
        chord=[n(deg+j) for j in [0,2,4,6]]
        chord=[p+12 if p<52 else p for p in chord]
        chord=sorted(chord)
        beat=lambda ch,p,t,l,v: s.note(ch,p,bar+t,l,v)
        hit=lambda ch,ns,t,l,v: s.chord(ch,ns,bar+t,l,v)
        drum=lambda p,t,v,l=.18:s.drum(p,bar+t,v,l)
        lead=[n(d)+12 for d in piece["melody"][i%8]]
        pattern=patterns[genre]
        for k,(d,l) in enumerate(pattern):
            if genre=="pad" and i%2 and k==1:continue
            beat(2,lead[k],d,l,65 if genre=="pad" else (75 if k==0 else 68))
        if i%4==3 and genre not in ("pad","piano"):
            beat(3,lead[2]+12,3.69,.23,43)
        if genre=="synth":
            hit(0,chord,0,1.76,66);hit(0,chord,2.02,1.82,63)
            for t in [0,.75,1.5,2,3.5]:beat(1,bass+(12 if t==3.5 else 0),t,.43,85)
            for k in range(8):beat(3,chord[k%4]+12,k*.5,.22,53 if k%2 else 62)
        elif genre=="piano":
            beat(1,bass,0,2.1,65);beat(1,bass+7,2.35,1.29,59)
            for k,j in enumerate([0,1,2,3,0,2,1,3]):beat(0,chord[j],k*.5,.68,53+(9 if k%4==0 else 0))
            if i>=8 and i%2==0:beat(3,lead[1]+12,3.46,.46,41)
        elif genre=="pad":
            hit(0,chord,0,3.91,66);beat(1,bass,0,3.84,62)
            beat(3,chord[2]+12,.32,2.7,43)
            if i%2==1:beat(3,chord[1]+24,3.13,.73,37)
        elif genre=="bossa":
            for t,l in [(0,.53),(1.51,.45),(2.51,.44),(3.54,.36)]: hit(0,chord,t,l,73 if t==0 else 62)
            for t,note,l in [(0,bass,1.22),(1.52,bass+7,.39),(2,bass+7,1.14),(3.51,bass+12,.35)]:beat(1,note,t,l,83)
            if i>=8:beat(3,chord[1]+12,1.12,.42,52);beat(3,chord[2]+12,3.09,.49,50)
        elif genre=="acoustic":
            for k,j in enumerate([0,2,1,3,1,2,3,2]):beat(0,chord[j],k*.5,.73,76 if k in (0,4) else 61)
            beat(1,bass,0,1.50,77);beat(1,bass+7,2,1.29,70)
            if i>=8 and i%2==0:beat(3,lead[2]+12,3.15,.67,44)
        elif genre=="dance":
            for t in [.50,1.50,2.50,3.50]:hit(0,chord,t,.27,79)
            for k in range(8):beat(1,bass+(12 if k%4==3 else 0),k*.5+.03,.32,86 if k%2==0 else 74)
            if i>=8:
                for t in [0.75,1.75,2.75,3.75]:beat(3,chord[3]+12,t,.20,51)
        elif genre=="indie":
            for t,l in [(0,.83),(1,.34),(1.5,.39),(2.5,.63),(3.5,.37)]:hit(0,chord[:3] if t<2 else chord[1:],t,l,76 if t%1==0 else 65)
            for t,d,l in [(0,0,.83),(1,0,.42),(1.5,7,.37),(2,12,.72),(3,7,.78)]:beat(1,bass+d,t,l,83)
            if i>=8:hit(3,chord,0,1.9,55);hit(3,chord[1:],2.54,1.12,53)
        else:
            for t,l in [(.06,1.01),(1.69,.43),(2.61,.57),(3.67,.27)]:hit(0,chord,t,l,74 if t<1 else 59)
            for t,d,l in [(0,0,.73),(1.33,12,.23),(1.68,7,.33),(2.07,0,.87),(3.48,7,.41)]:beat(1,bass+d,t,l,88)
            if i>=8:
                for t in [.67,1.67,2.67,3.67]:beat(3,chord[2]+12,t,.28,52)
        if drums:
            for k in range(8):
                swing=.063 if genre=="soul" and k%2 else 0
                drum(70 if genre=="bossa" else 42,k*.50+swing,58 if k%2==0 else 41,.14)
            if genre=="dance":
                for t in [0,1,2,3]:drum(36,t,92)
                for t in [1,3]:drum(39,t+.015,79)
            elif genre=="bossa":
                for t in [0,1.52,2,3.52]:drum(36,t,66 if t%1==0 else 52)
                for t in ([0,1.5,3] if i%2==0 else [1,2]):drum(75,t+.014,66)
            else:
                for t in ([0,1.54,2.55] if i%2 else [0,2]):drum(36,t,82)
                for t in [1,3]:drum(37 if genre=="soul" else 38,t+.016,75)
                if i%4==3:drum(38,3.75,46)
            if i==8 and genre!="bossa":drum(49,0,65,.76)
    # A sustained tonic chord resolves every excerpt, with space for the reverb to decay.
    s.chord(0,[n(0)+12,n(2)+12,n(4)+12,n(8)+12],64,3.2,69)
    s.note(1,key,64,2.87,79);s.note(2,n(7)+12,64,2.72,67)
    if drums:s.drum(36,64,77);s.drum(42 if genre in ("soul","bossa") else 49,64,54,.8)
    s.finish(name,68,2.4 if genre=="pad" else 1.8,piece["title"])
