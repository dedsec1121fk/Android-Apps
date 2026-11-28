"""Read Android gfxinfo frame durations using documented CSV column names."""
import csv,math

def frame_durations(text):
    inside=False; columns=None; durations=[]
    for raw in text.splitlines():
        line=raw.strip()
        if line=='---PROFILEDATA---':
            inside=not inside;columns=None;continue
        if not inside or not line:continue
        values=next(csv.reader([line]))
        if values and values[0]=='Flags':
            try:columns=tuple(values.index(key) for key in ('Flags','IntendedVsync','FrameCompleted'))
            except ValueError:columns=None
            continue
        if columns is None:continue
        try:flag,start,complete=(int(values[i]) for i in columns)
        except (ValueError,IndexError):continue
        if flag!=0 or start<=0 or complete<=start:continue
        durations.append((complete-start)/1_000_000)
    return durations

def summarize(frames,refresh_rate=60.0):
    if not frames:return None
    ordered=sorted(frames);n=len(ordered)
    deadline=1000/max(1.0,refresh_rate)
    return {'frames':n,'median_ms':round((ordered[(n-1)//2]+ordered[n//2])/2,2),
            'p95_ms':round(ordered[math.ceil(n*.95)-1],2),'max_ms':round(ordered[-1],2),
            'over_budget':sum(d>deadline for d in ordered),'budget_ms':round(deadline,2)}

if __name__=='__main__':
    sample='''Window A
---PROFILEDATA---
Flags,IntendedVsync,Vsync,FrameCompleted,GpuCompleted,DisplayPresentTime,
0,1000000000,1000000000,1016000000,1020000000,9999999999,
1,1000000000,1000000000,1100000000,1120000000,9999999999,
0,2000000000,2000000000,2050000000,2051000000,9999999999,
0,3000000000,3000000000,0,0,0,
---PROFILEDATA---
Window B
---PROFILEDATA---
Flags,IntendedVsync,FrameCompleted,Other,
0,1000000000,4000000000,123,
---PROFILEDATA---'''
    assert frame_durations(sample)==[16.0,50.0,3000.0]
    s=summarize(frame_durations(sample),60)
    assert s['median_ms']==50 and s['p95_ms']==3000 and s['over_budget']==2
    assert summarize([]) is None
    print('[PASS] framestats named columns, excluded flagged frames, long stalls and percentile')
