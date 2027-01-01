"""Offline recognition on synthetic fixtures only. No audio leaves the runner."""
import hashlib
import subprocess
import tempfile
import time
import wave
import traceback
from pathlib import Path
import numpy as np
import onnxruntime as ort

BASE="https://huggingface.co/remiai3/STT_MODELS_FOR_APP/resolve/667748c1d78e6d9265e8c4cba804095842e99047/"
HASHES = {"hi":"915c71e04dd7e5378a4057fdebb252b3a587188e4e99db6d7ce0909ad5ad05fa",
          "te":"710f176e33080f1be84b4f38bb5f33be3f522dcf4f191bf4d5cc89f7a85924f3"}

def get(root, name, sha=None):
    dest=root/name
    subprocess.run(["curl","--proto","=https","--proto-redir","=https","-fsSL","--retry","1","--max-time","100",
                    "--max-filesize","210000000","-o",str(dest),BASE+name+"?download=true"],check=True)
    digest=hashlib.sha256(dest.read_bytes()).hexdigest()
    print("Indic asset",name,digest,flush=True)
    if sha and digest!=sha:
        raise ValueError("Unexpected file version")
    return dest

def features(samples,bins):
    # NeMo-style centered STFT, Slaney scale and per-channel normalization.
    def mel(x):
        return np.where(x<1000,x*.015,15+np.log(np.maximum(x,1)/1000)*27/np.log(6.4))
    m=np.linspace(0,mel(8000),bins+2)
    h=np.where(m<15,m/.015,1000*np.exp((m-15)*np.log(6.4)/27))
    freqs=np.fft.rfftfreq(512,1/16000)
    slopes=h[:,None]-freqs[None,:]
    lower=-slopes[:-2]/np.diff(h)[:-1,None]
    upper=slopes[2:]/np.diff(h)[1:,None]
    bank=np.maximum(0,np.minimum(lower,upper))*2/(h[2:]-h[:-2])[:,None]
    signal=np.append(samples[:1],samples[1:]-.97*samples[:-1])
    blocks=np.lib.stride_tricks.sliding_window_view(np.pad(signal,256,mode='reflect'),512)[::160]
    power=abs(np.fft.rfft(blocks*np.pad(np.hanning(400),56)))**2
    spec=np.log(bank@power.T+2**-24)
    return ((spec-spec.mean(axis=1,keepdims=True))/(spec.std(axis=1,keepdims=True,ddof=1)+1e-5)).astype('float32')

def evaluate(root, lang,tokens):
    opt=ort.SessionOptions()
    opt.intra_op_num_threads=2
    opt.inter_op_num_threads=1
    model=ort.InferenceSession(str(get(root,"indic_conformer_"+lang+".onnx",HASHES[lang])),opt,providers=["CPUExecutionProvider"])
    meta=model.get_inputs()
    print("Indic model",lang,[(i.name,i.type,i.shape) for i in meta+model.get_outputs()],flush=True)
    for clip in sorted(Path("dist/speech-probes").glob(lang+"-*.wav")):
        with wave.open(str(clip)) as handle:
            pcm=np.frombuffer(handle.readframes(handle.getnframes()),dtype='<i2').astype('float32')/32768.
        start=time.monotonic()
        shape=meta[0].shape
        data=pcm
        size=len(data)
        if len(shape)==3:
            data=features(pcm,next((d for d in shape[1:] if isinstance(d,int) and d in [64,80,128]),80))
            size=data.shape[1]
            if shape[2]==data.shape[0]: data=data.T
        feed={meta[0].name:data[None]}
        for i in meta[1:]:
            feed[i.name]=np.array([size],dtype=np.int32 if i.type=="tensor(int32)" else np.int64)
        out=model.run(None,feed)
        probs=out[0][0]
        print("Indic tensors",clip.stem,[tuple(x.shape) for x in out],flush=True)
        if probs.ndim!=2: continue
        if probs.shape[0]>probs.shape[1] and probs.shape[0]>500:probs=probs.T
        ids=probs.argmax(-1)
        unique=[int(k) for i,k in enumerate(ids) if (i==0 or k!=ids[i-1]) and k!=probs.shape[1]-1]
        text=''.join(tokens.get(k,'?') for k in unique).replace("▁"," ").strip()
        print("Indic recognition",clip.stem,repr(text),unique[:22],round(time.monotonic()-start,3),flush=True)

if __name__=="__main__":
    with tempfile.TemporaryDirectory() as d:
        root=Path(d)
        vocab=get(root,"tokens.txt").read_text().splitlines()
        tokens={int(row.rsplit(' ',1)[1]):row.rsplit(' ',1)[0] for row in vocab if row.strip()}
        print("Indic vocabulary",len(tokens),list(tokens.items())[-3:])
        for lang in HASHES:
            try: evaluate(root,lang,tokens)
            except Exception: traceback.print_exc()
