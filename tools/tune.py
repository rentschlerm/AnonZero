"""Measures wake-name hits, false alarms and voice separation on synthetic speech."""
import sys,itertools,numpy as np,sherpa_onnx as so,sentencepiece as spm,glob
A='app/src/main/assets/voice/';sp=spm.SentencePieceProcessor(model_file='build/m/bpe.model')
rng=np.random.default_rng(0)
NAMES=['ELENA','SOFIA','CLARA','ISABEL','GABRIELA','MARIA','MIGUEL','GABRIEL','ANTONIO','RAFAEL']
def tts(d):
    m=[x for x in glob.glob(d+'/*.onnx')][0]
    return so.OfflineTts(so.OfflineTtsConfig(model=so.OfflineTtsModelConfig(vits=so.OfflineTtsVitsModelConfig(model=m,tokens=d+'/tokens.txt',data_dir=d+'/espeak-ng-data'),num_threads=4)))
def to16(a):
    x=np.array(a.samples,dtype=np.float32);n=int(len(x)*16000/a.sample_rate)
    return np.interp(np.linspace(0,len(x)-1,n),np.arange(len(x)),x).astype(np.float32)
def pad(x,snr=None):
    x=np.concatenate([np.zeros(12000,np.float32),x*0.5/max(1e-6,abs(x).max()),np.zeros(12000,np.float32)])
    lvl=np.sqrt((x**2).mean())
    return (x+rng.normal(0,lvl*10**(-(snr if snr is not None else 40)/20),len(x))).astype(np.float32)
def spot(kws,x):
    s=kws.create_stream();hits=[]
    for i in range(0,len(x),1600):
        s.accept_waveform(16000,x[i:i+1600])
        while kws.is_ready(s):
            kws.decode_stream(s);r=kws.get_result(s)
            if r: hits.append(i+1600);kws.reset_stream(s)
    return hits
def mk(name,score,thr,bare):
    L=[' '.join(sp.encode('HEY '+name,out_type=str))+f' :{score} #{thr} @HEY']
    if bare:L.append(' '.join(sp.encode(name,out_type=str))+f' :{score} #{bare} @BARE')
    open('/tmp/k.txt','w').write('\n'.join(L)+'\n')
    return so.KeywordSpotter(tokens=A+'tokens.txt',encoder=A+'encoder.onnx',decoder=A+'decoder.onnx',joiner=A+'joiner.onnx',keywords_file='/tmp/k.txt',num_threads=2)
en=tts('build/m/vits-piper-en_US-libritts_r-medium');es=tts('build/m/vits-piper-es_ES-sharvard-medium')
ids=[int(i) for i in rng.choice(900,40,replace=False)]
say=lambda t,i,sp_=1.0:to16(en.generate(t,sid=i,speed=sp_))
NEG=["I left the keys in the arena yesterday and we had dinner","Hey, a llama walked past the antenna on the roof","The weather is a lot cooler in the evening so bring a jacket","Hey Lena, hey Helen, hey Alina, are you all coming","She said hello and then they went to the market to buy rice","Hey can you pass me the remote, the game is starting","He explained the whole plan in less than an hour","Hey man how is it going, did you see the message I sent"]
neg=[pad(say(t,i),25) for t in NEG for i in ids[:8]]
print('negatives seconds',sum(len(x) for x in neg)/16000)
for name in NAMES:
    hey=[say('Hey '+name.title()+'.',i) for i in ids]+[to16(es.generate('Hey '+name.title()+'.',sid=k%2,speed=.8+.1*k)) for k in range(6)]
    bare=[say(name.title()+'.',i) for i in ids]
    for score,thr,b in ([(1.5,.25,0),(2,.15,.35),(3,.1,.25)] if name=='ELENA' else [(2,.15,0)]):
        k=mk(name,score,thr,b)
        r=lambda xs,snr:np.mean([bool(spot(k,pad(x,snr))) for x in xs])
        print(name,sp.encode('HEY '+name,out_type=str),score,thr,b,'hey clean %.2f'%r(hey[:40],None),'spanish accent %.2f'%r(hey[40:],None),'noise10dB %.2f'%r(hey[:40],10),'bare %.2f'%r(bare,None),'false',sum(len(spot(k,x)) for x in neg),flush=True)
ex=so.SpeakerEmbeddingExtractor(so.SpeakerEmbeddingExtractorConfig(model=A+'speaker.onnx',num_threads=4))
k=mk('ELENA',2,.15,0)
def emb(x):
    h=spot(k,x);e=h[0] if h else len(x)-12000
    seg=x[max(0,e-24000):e];s=ex.create_stream();s.accept_waveform(16000,seg);s.input_finished();v=np.array(ex.compute(s));return v/np.linalg.norm(v)
en_c={i:np.mean([emb(pad(say('Hey Elena.',i,q),30)) for q in(.9,1,1.05,1.1,.95)],0) for i in ids[:25]}
same=[];diff=[]
for i in ids[:25]:
    for snr in(30,10):
        v=emb(pad(say('Hey Elena.',i,1.03),snr))
        for j,c in en_c.items():(same if i==j else diff).append(float(v@c/np.linalg.norm(c)))
print('same',np.percentile(same,[0,5,10,50]).round(2),'diff',np.percentile(diff,[50,90,95,99,100]).round(2))
for t in(.3,.35,.4,.45,.5,.55,.6,.65):print(t,'owner accepted %.2f'%np.mean(np.array(same)>t),'others accepted %.3f'%np.mean(np.array(diff)>t))
