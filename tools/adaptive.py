"""Collect complete stand runs only. Keep earlier results independent."""
from pathlib import Path
import sys,csv,re
out=Path('docs/results/003')
out.mkdir(exist_ok=True)
def collect(path,marker,header,rows,name):
    data=Path(path).read_text().splitlines()
    assert any(l.startswith('LAB_RESULT ') for l in data),path
    records=[line[len(marker)+1:] for line in data if line.startswith(marker+',')]
    assert len(records)==rows and all(len(x.split(','))==len(header.split(',')) for x in records), (marker,len(records))
    (out/name).write_text('\n'.join([header,*records])+'\n')
if __name__=='__main__':
    for mode in sys.argv[1:]:
        if mode=='base':
            collect('run/lab/rpe.log','RPE',Path('docs/results/rpe.csv').read_text().splitlines()[0],10,'base.csv')
        elif mode in ('rpe','motion'):
            cols=Path('docs/results/rpe.csv').read_text().splitlines()[0].replace('reused,hits,misses','visits,rays,shapes').replace('cache_ns','admit_ns')
            cols+=',worker_ns,server_ns,maxCriticalGap,peakJobs,oldestJob,peakReservedCells,maxWarmEntries,maxPublishDelay,unserved,stale,rejected,cancelled,project_ns,packetBytes,graph_ns'
            collect('run/lab/'+mode+'.log','RPE',cols,10,mode+'.csv')
        elif mode=='vision':
            log='run/lab/vision.log'
            collect(log,'VISION','radius,rays,rotation,strategy,first,total,slabs,wrong,visits,ns',360,'vision.csv')
            collect(log,'QUALITY','radius,rays,rotation,mode,intersections,observed,occupied,ns',360,'coverage.csv')
            collect(log,'CACHE','radius,rays,rotation,mode,hit,key_ns,lookup_ns,insert_ns,total_ns,resident_cells',240,'cache.csv')
        elif mode=='idle':
            values=[]
            for server in ['vanilla','control','idle002','idle003']:
                for n in [1,2]:
                    line,=[l for l in Path(f'run/{server}/adaptive{n}.log').read_text().splitlines() if l.startswith('BASELINE ')]
                    prefix,ticks=line.split('[')
                    raw=[int(v) for v in ticks.rstrip(']').split(',')]
                    assert len(raw)==100 and min(raw)>0
                    values.append([server,n,*prefix.split()[1:],*raw])
            with (out/'idle.csv').open('w') as f:
                csv.writer(f,lineterminator='\n').writerows([['stand','trial','cpu_cores','heap','gc',*[f'tick_{i}_ns' for i in range(100)]],*values])
        else:raise ValueError(mode)
