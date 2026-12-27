"""Makes 16 kHz speech for the on-device test."""
import sys,os,glob,numpy as np,sherpa_onnx as so
d,o=sys.argv[1:];os.makedirs(o,exist_ok=True);rng=np.random.default_rng(1)
t=so.OfflineTts(so.OfflineTtsConfig(model=so.OfflineTtsModelConfig(vits=so.OfflineTtsVitsModelConfig(model=glob.glob(d+'/*.onnx')[0],tokens=d+'/tokens.txt',data_dir=d+'/espeak-ng-data'),num_threads=4)))
def w(f,text,sid,speed,snr=25):
    a=t.generate(text,sid=sid,speed=speed);x=np.array(a.samples,dtype=np.float32);n=int(len(x)*16000/a.sample_rate);x=np.interp(np.linspace(0,len(x)-1,n),np.arange(len(x)),x)
    x=np.concatenate([np.zeros(16000),x*.5/abs(x).max(),np.zeros(16000)]);x+=rng.normal(0,np.sqrt((x**2).mean())*10**(-snr/20),len(x))
    (np.clip(x,-1,1)*32767).astype('<i2').tofile(f'{o}/{f}.pcm')
for i,q in enumerate((.9,1,1.05,1.1,.95)): w(f'teach{i}','Hey Sofia.',101,q)
for i,q in enumerate((.97,1.03,1.08,.92,1,.95,1.05,.9)): w(f'owner{i}','Hey Sofia.',101,q,15)
for i,s in enumerate((12,55,210,333,408,512,640,777)): w(f'other{i}','Hey Sofia.',s,1)
for i,x in enumerate(('I left the keys on the sofa and we had dinner at home.','Hey, see if you can find the remote, the game is starting.','She said hello and then they went to the market to buy rice.')): w(f'talk{i}',x,300+i,1)
