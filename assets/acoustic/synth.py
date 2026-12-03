import numpy as np, wave, pathlib, json
P=pathlib.Path(__file__).parent; sr=44100
# Original synthetic damped resonators, no recorded samples.
def tone(f,d,kind='wood'):
 t=np.arange(round(sr*d))/sr
 modes={'wood':[(1,1,.09),(2.06,.18,.045),(3.7,.07,.022)],'bronze':[(1,1,.18),(2.01,.20,.11),(2.72,.09,.07),(4.12,.035,.04)],'felt':[(1,1,.14),(2,.22,.075),(3,.05,.04)],'ceramic':[(1,1,.13),(1.54,.18,.075),(2.48,.10,.045)]}[kind]
 y=sum(a*np.sin(2*np.pi*f*r*t)*np.exp(-t/tau) for r,a,tau in modes)
 y*=np.minimum(t/.014,1)*np.minimum((d-t)/.035,1).clip(0,1)
 return y
specs={
 '01-message':([(0,640,.30,'wood')],.34,.24),
 '02-priority':([(0,640,.28,'wood'),(.25,805,.32,'felt')],.62,.30),
 '03-reminder':([(0,720,.34,'ceramic'),(.32,570,.38,'ceramic')],.75,.26),
 '04-call':([(0,550,.45,'bronze'),(.46,690,.48,'bronze'),(1.0,550,.46,'bronze')],2.7,.34),
 '05-action-required':([(0,730,.28,'felt'),(.32,730,.30,'felt')],.68,.30),
 '06-alarm':([(0,480,.45,'felt'),(.50,600,.45,'felt'),(1.0,720,.55,'bronze'),(1.65,720,.50,'bronze')],2.7,.38),
}
for name,(events,d,level) in specs.items():
 y=np.zeros(round(d*sr))
 for start,f,dur,kind in events:
  a=tone(f,dur,kind); i=round(start*sr); y[i:i+len(a)]+=a
 y*=level/max(np.max(np.abs(y)),1e-9)
 with wave.open(str(P/(name+'.wav')),'wb') as w:
  w.setnchannels(1);w.setsampwidth(2);w.setframerate(sr);w.writeframes((y*32767).astype('<i2').tobytes())
patterns={'message':{'timings_ms':[0,85],'amplitudes':[0,110]},'priority':{'timings_ms':[0,85,105,125],'amplitudes':[0,145,0,175]},'reminder':{'timings_ms':[0,160],'amplitudes':[0,140]},'call':{'timings_ms':[0,300,180,300,1250],'amplitudes':[0,200,0,200,0],'repeat':'while ringing; use native call handling'},'action_required':{'timings_ms':[0,130,160,130],'amplitudes':[0,155,0,155]},'alarm':{'timings_ms':[0,250,200,250,650],'amplitudes':[0,190,0,210,0],'repeat':'native alarm policy'}}
(P/'haptics.json').write_text(json.dumps(patterns,indent=2)+'\n')
