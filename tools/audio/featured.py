"""Lead sheets for Moonlit Window and Signal at Dusk."""

from engine import Score

# Pitch, placement in beat, and length for each phrase. Chords are voiced by hand.
def night():
    s=Score(89,211)
    # Warm Rhodes, fingerstyle bass, mellow vibes and a second nylon string layer.
    s.channel(0,4,51,104,33,16);s.channel(1,33,62,100,6)
    s.channel(2,11,76,92,48,9);s.channel(3,24,86,77,38)
    s.channel(9,0,64,90,11,bank=128)
    chords=[
        (45,[56,59,61,64], [73,71,68]), (44,[54,59,63,66],[71,66,68]),
        (42,[52,56,57,61],[69,68,64]), (47,[54,57,61,64],[66,71,66]),
        (40,[51,54,56,59],[68,66,63]), (49,[53,59,62,68],[68,71,69]),
        (42,[52,56,57,61],[69,73,71]), (47,[51,57,59,64],[66,64,63]),
    ]
    for i in range(16):
        root,notes,mel=chords[i%8]
        b=i*4
        s.chord(0,notes,b+.018,1.39,73)
        s.chord(0,notes,b+1.68,.51,53)
        s.chord(0,notes[1:]+[notes[0]+12],b+2.54,1.13,60)
        s.note(1,root,b,1.30,91)
        s.note(1,root+7,b+1.69,.34,64)
        s.note(1,root+12 if i%3 else root+7,b+2.09,.73,77)
        neighbor=chords[(i+1)%8][0]
        s.note(1,neighbor+(1 if i%2==0 else -2),b+3.45,.40,66)
        s.drum(36,b,81); s.drum(36,b+2.55 if i%2 else b+2.05,73)
        if i%2:s.drum(36,b+3.63,46)
        for step in range(8):
            s.drum(42 if step!=7 or i%4!=2 else 46,b+step*.5+(.065 if step%2 else .0), (57 if not step%2 else 37)+(4 if step==4 else 0),.12)
        for k in [1.026,3.038]:s.drum(37,b+k,73 if i%2==0 else 76)
        if i%4==3:s.drum(38,b+3.805,35,.12)
        if i%4 in [0,2]:
            s.note(2,mel[0],b+.61,1.03,70);s.note(2,mel[1],b+1.92,.42,62)
            s.note(2,mel[2],b+2.62,.72,69)
        else:
            s.note(2,mel[0],b+.05,1.44,70);s.note(2,mel[1],b+2.10,.37,54)
            if i%4==3:s.note(2,mel[2],b+2.66,.98,62)
        if i>=8 or i%4==3:
            s.note(3,notes[2]+12,b+1.09,.50,56)
            s.note(3,notes[1]+12,b+3.08,.49,54)
    b=64
    s.chord(0,[51,54,56,59,66],b,4.2,76)
    s.note(1,40,b,3.38,88);s.note(2,68,b+.05,2.5,66)
    s.note(3,71,b+1.59,1.80,50)
    s.drum(36,b,64);s.drum(42,b,47)
    s.finish("night",68,2.3,"Moonlit Window")

def band():
    s=Score(145,42)
    s.channel(0,27,31,96,17,10);s.channel(1,34,61,105,3)
    s.channel(2,29,76,95,24);s.channel(3,25,91,93,18)
    s.channel(4,0,46,82,24);s.channel(9,0,64,96,14,bank=128)
    # Bright E-major band; chant-like guitar lead over syncopated upstrokes.
    chords=[
        (45,[52,57,61,64]),(47,[54,59,63,66]),(44,[51,56,59,63]),(49,[56,61,64,68]),
        (42,[49,54,57,61]),(47,[54,59,64,66]),(40,[47,52,56,59]),(40,[52,56,59,64]),
    ]
    motif=[
        [(0.50,71,.39),(1,73,.66),(2,76,.85),(3.5,73,.41)],
        [(0,71,1.18),(1.5,68,.34),(2,66,1.5)],
        [(0.5,68,.39),(1,71,.85),(2.5,73,.42),(3,71,.80)],
        [(0,68,1.29),(1.5,66,.35),(2,64,1.63)],
        [(0,66,.8),(1,69,.45),(1.5,71,.43),(2,73,1.5)],
        [(.5,71,.35),(1,73,.46),(1.5,76,.43),(2,78,1.12),(3.5,76,.37)],
        [(0,76,.85),(1.5,73,.42),(2,71,1.18)],
        [(0,68,1.42),(2.0,66,.72),(3,64,.81)],
    ]
    for i in range(24):
        b=4*i
        root,notes=chords[i%8]
        verse = 8<=i<16
        rhythm=([(.0,.62),(1.5,.42),(2.5,.44),(3.5,.37)] if verse else [(0,.42),(.5,.39),(1.5,.65),(2.5,.30),(3,.37),(3.5,.37)])
        for j,(d,l) in enumerate(rhythm):
            s.chord(0,notes[:3] if j%2==0 else notes[1:],b+d,l,77 if j%2==0 else 66,r=.016 if j%2==0 else .009)
        if verse:
            for d,p in [(.0,0),(.5,2),(1.5,3),(2.5,1),(3.5,2)]:
                s.note(3,notes[p]+12,b+d,.51,72)
        else:
            for d,l in [(0,1.15),(1.5,.63),(2.5,1.20)]:
                s.chord(3,notes[1:],b+d+.018,l,82,r=.019)
        s.note(1,root,b,.78,90);s.note(1,root,b+1,.35,72)
        s.note(1,root+7,b+1.5,.39,78)
        s.note(1,root+12 if i%4==3 else root,b+2,.77,87)
        s.note(1,root+7,b+3,.42,76)
        s.note(1,chords[(i+1)%8][0]-1,b+3.50,.40,73)
        for k in range(8):
            s.drum(46 if k==7 and i%2==1 else 42,b+k*.5,(66 if k%2==0 else 47)-6*verse,.17)
        for d in ([0,2,2.51] if i%2==0 else [0,1.5,2.51]):s.drum(36,b+d,93 if d==0 else 78)
        for d in [1.012,3.017]:s.drum(38,b+d,91 if not verse else 82)
        if i%8==7:
            for d,p in [(2.5,47),(2.75,45),(3.5,43),(3.75,41)]:s.drum(p,b+d,73)
        if i%8==0:s.drum(49,b,73 if i else 64,.75)
        for d,p,l in motif[i%8]:
            if verse:
                if d<1 or d>=2:s.note(4,p,b+d,l,69)
            else:
                s.note(2,p,b+d,l,77)
                if i>=16:
                    # Doubling the last refrain in thirds, with the tonic held against the dominant.
                    harmony={64:59,66:63,68:64,69:66,71:68,73:69,76:71,78:73}[p]
                    s.note(4,harmony,b+d+.02,l,65)
    b=96; s.chord(0,[47,52,56,59],b,3.3,85);s.chord(3,[59,64,68,71],b+.02,3.2,80)
    s.note(1,40,b,2.5,91);s.note(2,64,b,2.85,79);s.drum(36,b,90);s.drum(49,b,73,1.4)
    s.finish("band",100,1.8,"Signal at Dusk")
