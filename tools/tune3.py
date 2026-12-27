import sys
G=len(sys.argv)>1
src=open('tools/tune2.py').read().split("for n in NAMES:\n    for sc,th")[0]
src=src.replace("for n in NAMES:\n        [say","for n in ['SOFIA']:\n        [say").replace("for n in('Elena','Sofia')","for n in('Sofia',)")
MORE='''
MORE=NEG+["I bought a new sofa for the living room yesterday","So if you are free on Sunday we can go there","Hey so, for your information the shop is closed","He is so fair with everyone at the office","Sofia went to school with her brother","They have so few people working there today","Hey sofa lovers, welcome back to the show"]
negs=[]
def big(): return [pad(say(t,i),25) for t in MORE for i in ids[:24]]
ids=[101]+ids
if GEN:
    big()
    for i in ids:
        for q in(.9,.97,1,1.03,1.08): say('Hey Sofia.',i,q)
'''
src=src.replace("\nif GEN:",MORE+"\nif GEN:",1)
exec(src)
neg=big();print('RES negative minutes',sum(len(x) for x in neg)/16000/60)

F='build/m/sherpa-onnx-kws-zipformer-gigaspeech-3.3M-2024-01-01/'
def mk2(v,sc,th,enc,joi,paths=4):
    open('/tmp/k.txt','w').write('\n'.join(' '.join(sp.encode(x,out_type=str))+f' :{sc} #{th} @W{i}' for i,x in enumerate(v))+'\n')
    return so.KeywordSpotter(tokens=A+'tokens.txt',encoder=enc,decoder=A+'decoder.onnx',joiner=joi,keywords_file='/tmp/k.txt',num_threads=4,max_active_paths=paths)
V=['HEY '+x for x in SP['SOFIA']]
W=V+['HAY SOFIA','HEY SOPHIE A','HE SOFIA','A SOFIA','HEY SO FEE A','HEY SOFI','HEY SOPHIE','THEY SOFIA','HEY SAFIA','HEY SUFIA']
big8=(A+'encoder.onnx',A+'joiner.onnx');c='epoch-12-avg-2-chunk-16-left-64.onnx';full=(F+'encoder-'+c,F+'joiner-'+c)
Q=(.9,.97,1,1.03,1.08);clips={i:[pad(say('Hey Sofia.',i,q),15) for q in Q] for i in ids}
for tag,v,sc,th,m,ap in(('int8',V,2,.05,big8,4),('full',V,2,.05,full,4),('full16',V,2,.05,full,16),('int8wide',W,2,.05,big8,4),('fullwide',W,2,.05,full,8),('fullwide1.5',W,1.5,.05,full,8),('fullwide3',W,3,.05,full,8)):
    k=mk2(v,sc,th,*m,ap);h={i:np.mean([bool(spot(k,x)) for x in clips[i]]) for i in ids}
    f={}
    for j,x in enumerate(neg):
        n=len(spot(k,x))
        if n:t=MORE[j//24][:22];f[t]=f.get(t,0)+n
    print('RES',tag,'voice101 %.2f'%h[101],'all %.3f'%np.mean(list(h.values())),'voices under 60%%: %d of %d'%(sum(x<.6 for x in h.values()),len(h)),'false',f,flush=True)
