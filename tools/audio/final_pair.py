"""Lead sheets for Amber Transit and Evening Quartet."""

from engine import Score

def amber():
    s=Score(93,523)
    s.channel(0,4,44,98,30,8);s.channel(1,38,64,97,5);s.channel(2,56,78,83,38)
    s.channel(3,11,32,73,49);s.channel(9,0,62,103,12,bank=128)
    progression=[
        (43,[53,57,58,62],[70,69,67]),(43,[53,57,58,62],[65,67,69]),
        (44,[55,58,60,63],[72,70,67]),(46,[53,56,60,62],[65,68,70]),
        (39,[51,55,58,62],[74,72,70]),(41,[53,57,60,63],[72,69,65]),
        (43,[53,57,58,62],[67,70,74]),(38,[50,54,57,60],[72,69,66])]
    for i in range(16):
        root,notes,lead=progression[i%8];b=i*4
        for t,l,v in [(0,.64,73),(.84,.28,58),(1.65,.37,67),(2.57,.64,70),(3.67,.29,55)]:
            s.chord(0,notes,b+t,l,v)
        for t,d,l in [(0,0,1.14),(1.57,12,.40),(2.06,0,.73),(3.34,7,.51)]:s.note(1,root+d,b+t,l,84)
        tlist=[(.04,.74),(1.65,.47),(2.58,.58)] if i%2==0 else [(.56,.37),(1.07,.83),(2.62,1.04)]
        for (t,l),key in zip(tlist,lead):s.note(2,key,b+t,l,62 if i%2 else 70)
        if i>=8:
            s.note(3,notes[2]+12,b+1.03,.49,58)
            s.note(3,notes[1]+12,b+3.05,.55,52)
        for t,v in [(0,96),(1.67,81),(2.63,84)]:s.drum(36,b+t,v)
        if i%2==0:s.drum(36,b+3.85,52)
        for t,v in [(1.034,88),(3.044,91)]:s.drum(38,b+t,v);s.drum(39,b+t+.006,v-14)
        for j in range(8):s.drum(42,b+j*.5+(.08 if j%2 else 0),61 if not j%2 else 36,.13)
        if i%4==3:s.drum(46,b+3.61,44,.25)
    s.chord(0,[53,57,58,62,67],64,2.86,74);s.note(1,43,64,2.60,83);s.note(2,67,64,1.66,67)
    s.drum(36,64,86);s.drum(42,64,58);s.finish("amber",67,1.8,"Amber Transit")

def echo():
    s=Score(85,2181)
    s.channel(0,48,39,81,57);s.channel(1,42,55,97,45);s.channel(2,40,74,88,54)
    s.channel(3,46,83,78,58)
    C=[(45,[52,57,61], [73,71,69]),(40,[52,56,59],[71,68,64]),(42,[52,54,57,61],[69,71,73]),
       (38,[50,54,57,61],[74,73,69]),(47,[50,54,59],[71,69,66]),(40,[52,56,59,62],[68,71,74]),
       (45,[52,57,61],[73,71,69]),(45,[52,57,61],[68,69,69])]
    # Lilting chamber miniature in 3/4. A cello line answers the violin in the second half.
    for i in range(20):
        grouping=[0,1,2,3,4,5,6,7,3,4,2,5,0,1,2,3,4,5,6,7]
        root,notes,mel=C[grouping[i]];b=i*3
        s.chord(0,notes,b,2.87,61 if i<8 else 66,r=.011)
        s.note(1,root,b,1.69,68)
        if i>=8:s.note(1,root+7,b+1.91,.94,60)
        for j in range(3):
            s.note(3,notes[j%len(notes)]+(12 if j%2 else 0),b+j+.02,1.12,55 if j==0 else 48)
        notesLength=[(0,1.39),(1.50,.42),(2.0,.91)] if i%2==0 else [(0,.86),(1,.42),(1.50,1.37)]
        if i in (7,19):notesLength=[(0,.90),(1,1.88)]
        for (t,l),key in zip(notesLength,mel):s.note(2,key,b+t,l,68 if t==0 else 62)
    s.chord(0,[52,57,61],60,3.42,64);s.note(1,45,60,3.22,69);s.note(2,69,60,3.05,62)
    s.chord(3,[57,61,64,69],60.05,2.4,57,r=.09)
    s.finish("echo",63.5,2.05,"Evening Quartet")
