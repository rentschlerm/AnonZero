"""Writes the wake phrases for each name, with the spellings the listener hears them as. A plus marks a whole phrase. See tools/tune3.py."""
import os,sentencepiece as spm
sp=spm.SentencePieceProcessor(model_file='build/m/bpe.model');o='app/src/main/assets/names';os.makedirs(o,exist_ok=True)
N={'sofia':['SOFIA','SOPHIA','SO FIA','SOFEA','+HAY SOFIA','+HEY SOPHIE A','+HE SOFIA','+A SOFIA','+HEY SO FEE A','+HEY SOFI','+HEY SOPHIE','+THEY SOFIA','+HEY SAFIA','+HEY SUFIA'],'isabel':['ISABEL','ISABELLE','IS A BELL'],'clara':['CLARA','CLAIRA','CLARE A','KLARA']}
for n,v in N.items():
    open(f'{o}/{n}.txt','w').write('\n'.join(' '.join(sp.encode(x[1:] if x[0]=='+' else 'HEY '+x,out_type=str))+f' :2.0 #0.05 @{n.upper()}{i}' for i,x in enumerate(v))+'\n')
