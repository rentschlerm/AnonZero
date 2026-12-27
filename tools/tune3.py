import sys
G=len(sys.argv)>1
src=open('tools/tune2.py').read().split("for n in NAMES:\n    for sc,th")[0]
src=src.replace("for n in NAMES:\n        [say","for n in ['SOFIA']:\n        [say").replace("for n in('Elena','Sofia')","for n in('Sofia',)")
MORE='''
MORE=NEG+["I bought a new sofa for the living room yesterday","So if you are free on Sunday we can go there","Hey so, for your information the shop is closed","He is so fair with everyone at the office","Sofia went to school with her brother","They have so few people working there today","Hey sofa lovers, welcome back to the show"]
negs=[]
def big(): return [pad(say(t,i),25) for t in MORE for i in ids[:24]]
if GEN: big()
'''
src=src.replace("\nif GEN:",MORE+"\nif GEN:",1)
exec(src)
neg=big();print('RES negative minutes',sum(len(x) for x in neg)/16000/60)
V=SP['SOFIA'];E=V+['SOFIYA','SOFEE A','SO FEE A','SO FEAR','SUFIA']
for tag,v in(('base',V),('extra',E)):
    for sc,th in((2,.15),(2,.05),(3,.1),(3,.05),(4,.05),(5,.03)):
        k=kws([' '.join(sp.encode('HEY '+x,out_type=str)) for x in v],0,sc,th)
        q=[1,.9,1.1];xs=[say('Hey Sofia.',i,s) for i in ids for s in q]
        h=[bool(spot(k,pad(x,10))) for x in xs];h5=[bool(spot(k,pad(x,5))) for x in xs]
        f={}
        for j,x in enumerate(neg):
            c=len(spot(k,x))
            if c:t=MORE[j//24][:22];f[t]=f.get(t,0)+c
        print('RES',tag,sc,th,'noise10 %.3f noise5 %.3f'%(np.mean(h),np.mean(h5)),'false',f,flush=True)
