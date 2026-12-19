"""Validate 0.6.1 LIVE receipts before comparing throughput or publication outcomes."""
import json
import sys
from pathlib import Path
from statistics import median

def require(condition, description):
    if not condition:
        raise ValueError(description)

def load(root, name, sizes, modes, duration):
    rows=json.loads((root/name/'measurements.json').read_text())
    require([(r['n'],r['profile']) for r in rows]==[(n,k) for n in sizes for k in modes],name+' order')
    require(len({(r['git'],r['mod_sha256'],r['cpu'],r['seed'],r['world']) for r in rows})==1,name+' inputs')
    for r in rows:
        require(r['paced'] and r['requested_s']==duration and r['wall_ns']>=duration*10**9,name+' duration')
        require(r['active']==r['n'] and 0<=r['completed']<=r['goals'],name+' population')
        require(r['balance']==0 and r['stock']+r['loose']+r['solid']==r['goals']+2*r.get('assignedGoals',0),
                name+' balance')
        agents=[tuple(map(int,token.split(':'))) for token in r['service'].split(',')]
        require(len(agents)==r['n'] and all(len(t)==3 and min(t)>=0 for t in agents),name+' service')
        require(max(t[0] for t in agents)==r['lag'] and sum(t[1] for t in agents)==r['starvedAgentTicks']
                and sum(t[1]>0 for t in agents)==r['affected'] and sum(t[2]==0 for t in agents)==r['unserved'],
                name+' counts')
        if 'assignedGoals' in r:
            require(0<=r['doneGoals']<=r['assignedGoals'] and
                    0<=r['studiesCompleted']<=r['studiesStarted']<=r['assignedGoals'] and
                    r['applied']==r['conceptUses']+r['pairedUses'] and 0<=r['applied']<=r['doneGoals'],
                    name+' goals')
            if r['profile'] in ('bare','class'):
                require(r['studiesStarted']==0 and r['pairedUses']==0,name+' experiments disabled')
            if r['profile'] in ('bare','trial'):
                require(r['records']==0 and r['conceptUses']==0,name+' concepts disabled')
    return rows

def routes(root,name):
    for r in load(root,name,[500],['on','off'],23):
        jobs=r['jobs'].split(',')
        outcomes=r['outcomes'].split(',')
        require(len(jobs)==len(outcomes)==r['travel']==6 and outcomes.count('DONE-ARRIVED')==r['arrived'],'journeys')
        print(name,r['profile'],r['arrived'],'/6',outcomes,'max publish wait ms',
              round(max(int(job.split(':')[3]) for job in jobs)/1e6,2))
        if name=='recheck':
            require(r['arrived']==6 and all(job.startswith('ACCEPTED:') for job in jobs),'route publication')

def report(root):
    sizes=[1,10,50,100,250,500]
    order=['bare','trial','class','joint']
    rows=load(root,'short',sizes,order+order[::-1],16)
    for n in sizes:
        group=[r for r in rows if r['n']==n]
        print('short',n,'max lag',max(r['lag'] for r in group),'p95 median',round(median(r['p95_ms'] for r in group),3),
              ' '.join(k+'='+str(sum(r[k] for r in group)) for k in ('completed','goals','doneGoals','assignedGoals',
                  'studiesStarted','studiesCompleted','acquired','applied','affected','starvedAgentTicks','unserved')))
    routes(root,'routes')
    for n,duration in [(100,1800),(250,1800),(500,3600)]:
        name='long'+str(n)
        r,=load(root,name,[n],['joint'],duration)
        progress=json.loads((root/name/f'progress-{n}.json').read_text())
        require(progress and [x['step'] for x in progress]==list(range(1200,r['ticks']+2,1200)),name+' progress')
        series=progress+[r]
        for k in ('goals','completed','assignedGoals','doneGoals','studiesCompleted','applied'):
            require(all(a[k]<=b[k] for a,b in zip(series,series[1:])),name+' counter '+k)
        print(name,'seconds',round(r['wall_ns']/1e9,3),'samples',len(progress),'windows with new completions',
              sum(a['doneGoals']<b['doneGoals'] for a,b in zip([{'doneGoals':0}]+progress,progress)),
              'cohort peak',r['peakCohortStudies'],'completed',r['completed'],r['goals'],r['doneGoals'],r['assignedGoals'])
    routes(root,'recheck')

if __name__=='__main__':
    report(Path(sys.argv[1]))
