import runpy,sys,glob,os,re,numpy as np,sherpa_onnx as so
sys.argv=sys.argv[:1]+(['gen'] if len(sys.argv)>1 else [])
src=open('tools/tune.py').read().split("if GEN:")[0];exec(src)
NAMES=['ELENA','SOFIA','ISABEL','CLARA','MARIA']
PH={'ELENA':['EH1 L EY1 N AH0','IH0 L EY1 N AH0','AH0 L EY1 N AH0','EH0 L EH1 N AH0','EH2 L EH1 N AA0','AH0 L IY1 N AH0'],
 'SOFIA':['S OW0 F IY1 AH0','S AH0 F IY1 AH0','S OW1 F IY0 AH0'],'ISABEL':['IH1 Z AH0 B EH2 L','IH0 S AH0 B EH1 L','IY0 S AA0 B EH1 L'],
 'CLARA':['K L AE1 R AH0','K L EH1 R AH0','K L AA1 R AH0'],'MARIA':['M ER0 IY1 AH0','M AH0 R IY1 AH0','M AA0 R IY1 AH0']}
SP={'ELENA':['ELENA','ELAINA','ALENA','ALAYNA','A LENA','ELAINE A','ELLENA','ILENA','HELENA'],'SOFIA':['SOFIA','SOPHIA','SO FIA','SOFEA'],'ISABEL':['ISABEL','ISABELLE','IS A BELL'],'CLARA':['CLARA','CLAIRA','CLARE A','KLARA'],'MARIA':['MARIA','MARIAH','MAREA']}
hy=lambda n,k:to16(es.generate('Jei '+n.title()+'.',sid=k%2,speed=.8+.05*k))
if GEN:
    for n in NAMES:
        [say('Hey '+n.title()+'.',i) for i in ids];[hy(n,k) for k in range(8)]
    [say('Hey '+n+'.',i,q) for n in('Elena','Sofia') for i in ids for q in(.9,1,1.05,1.1,.95,1.03)]
    pickle.dump(cache,open(C,'wb'));sys.exit()
D=[d for d in glob.glob('build/m/sherpa-onnx-kws-zipformer-zh-en*') if os.path.isdir(d)]
if D:
    D=D[0];print(os.listdir(D));toks={l.split()[0] for l in open(D+'/tokens.txt',encoding='utf8')};print(sorted(t for t in toks if re.match('^[A-Z]',t))[:90])
def kws(lines,ph,score,thr):
    open('/tmp/k.txt','w').write('\n'.join(f'{l} :{score} #{thr} @W{i}' for i,l in enumerate(lines))+'\n')
    f=(lambda p:sorted(glob.glob(f'{D}/{p}*chunk-16-left-64*.onnx'),key=lambda x:('int8' not in x))[0]) if ph else (lambda p:A+p+'.onnx')
    return so.KeywordSpotter(tokens=(D+'/' if ph else A)+'tokens.txt',encoder=f('encoder'),decoder=f('decoder'),joiner=f('joiner'),keywords_file='/tmp/k.txt',num_threads=4)
def ev(tag,k,n):
    hey=[say('Hey '+n.title()+'.',i) for i in ids];sp_=[hy(n,q) for q in range(8)]
    r=lambda xs,snr:np.mean([bool(spot(k,pad(x,snr))) for x in xs])
    print(tag,n,'clean %.2f'%r(hey,None),'noise10 %.2f'%r(hey,10),'noise5 %.2f'%r(hey,5),'spanish %.2f'%r(sp_,None),'false/4.5min',sum(len(spot(k,x)) for x in neg),flush=True)
for n in NAMES:
    for sc,th in((2,.15),(2,.08)): ev(f'spell {sc} {th}',kws([' '.join(sp.encode('HEY '+v,out_type=str)) for v in SP[n]],0,sc,th),n)
    if D:
        for sc,th in((1,.25),(1.5,.15),(2,.1)):
            try: ev(f'phone {sc} {th}',kws(['HH EY1 '+v for v in PH[n]],1,sc,th),n)
            except Exception as e: print('ERR',e)
for m in sorted(glob.glob('build/m/spk/*.onnx')):
    ex=so.SpeakerEmbeddingExtractor(so.SpeakerEmbeddingExtractorConfig(model=m,num_threads=4))
    def emb(x):
        s=ex.create_stream();s.accept_waveform(16000,x);s.input_finished();v=np.array(ex.compute(s));return v/np.linalg.norm(v)
    seg=lambda n,i,q,snr:pad(say('Hey '+n+'.',i,q),snr)[7000:-7000]
    for n in('Sofia',):
        c={i:np.mean([emb(seg(n,i,q,30)) for q in(.9,1,1.05,1.1,.95)],0) for i in ids}
        S=[];F=[]
        for i in ids:
            for snr in(30,12):
                v=emb(seg(n,i,1.03,snr))
                for j,u in c.items():(S if i==j else F).append(float(v@u/np.linalg.norm(u)))
        S=np.array(S);F=np.array(F);print(os.path.basename(m),n,*['owner%.0f%%@%.2f->others%.1f%%'%(100*q,np.quantile(S,1-q),100*(F>np.quantile(S,1-q)).mean()) for q in(.99,.95,.9)],flush=True)
