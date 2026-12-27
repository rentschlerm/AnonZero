"""Chooses which spellings of the name to listen for: most hits, no triggers on near-miss phrases, checked on unseen voices."""
import sys;G=len(sys.argv)>1
exec(open('tools/tune.py').read().split("\nif GEN:")[0].replace("neg=[pad","neg=lambda:[pad"))
NEAR=["Hey, see if you can find the remote, the game is starting.","I left the keys on the sofa and we had dinner at home.","She said hello and then they went to the market to buy rice.","Hey, see for yourself, it is really good.","They saw fear in his eyes.","Hey, so if you are free on Sunday we can go there.","He is so fair with everyone at the office.","Hey so, for your information the shop is closed.","Hey sofa lovers, welcome back to the show.","They so far have not replied to us.","A sofa like that costs too much.","He's a fierce player on the team.","Hey, sophomore year was the best.","Say so if you are tired."]+NEG
ids=[101]+ids;test=[i for i in range(3,900,31) if i not in ids][:26];Q=(.9,.97,1,1.03,1.08)
hit=lambda I:[(i,pad(say('Hey Sofia.',i,q),15)) for i in I for q in Q]
bad=lambda I:[(t,pad(say(t,i),25)) for t in NEAR for i in I]
H,B,H2,B2=hit(ids),bad(ids[:12]),hit(test),bad(test[:12])
if GEN: pickle.dump(cache,open(C,'wb'));sys.exit()
def mk4(v,th):
    open('/tmp/k.txt','w').write('\n'.join(' '.join(sp.encode(x,out_type=str))+f' :2.0 #{th} @W{i}' for i,x in enumerate(v))+'\n')
    return so.KeywordSpotter(tokens=A+'tokens.txt',encoder=A+'encoder.onnx',decoder=A+'decoder.onnx',joiner=A+'joiner.onnx',keywords_file='/tmp/k.txt',num_threads=4)
def run(v,th,H,B):
    k=mk4(v,th);h={n for n,(i,x) in enumerate(H) if spot(k,x)};f=[t for t,x in B if spot(k,x)];return h,f
S=['HEY SOFIA','HEY SOPHIA','HEY SO FIA','HEY SOFEA','HAY SOFIA','HEY SOPHIE A','HE SOFIA','A SOFIA','HEY SO FEE A','HEY SOFI','HEY SOPHIE','THEY SOFIA','HEY SAFIA','HEY SUFIA','HAY SOPHIA','HE SOPHIA','A SOPHIA','HEY SO FEAR']
show=lambda f:{t[:24]:f.count(t) for t in set(f)}
R={v:run([v],.05,H,B) for v in S}
for v,(h,f) in R.items(): print('RES',v,'hits %.2f'%(len(h)/len(H)),'false',len(f),show(f),flush=True)
for cap in(0,1,3):
    got=set();pick=[]
    while True:
        c=[(len(R[v][0]-got),v) for v in S if v not in pick and len(R[v][1])<=cap]
        if not c or max(c)[0]<2: break
        n,v=max(c);pick.append(v);got|=R[v][0]
    for th in(.05,.12):
        for tag,HH,BB in(('chosen on',H,B),('UNSEEN',H2,B2)):
            h,f=run(pick,th,HH,BB);per={}
            for n,(i,_) in enumerate(HH): per.setdefault(i,[]).append(n in h)
            print('RES cap',cap,'th',th,tag,'hits %.3f'%(len(h)/len(HH)),'worst voice %.2f'%min(np.mean(x) for x in per.values()),'false %d of %d'%(len(f),len(BB)),show(f),pick,flush=True)
