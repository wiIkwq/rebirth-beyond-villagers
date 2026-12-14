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
