"""Collect only complete, validated dedicated runs. Execute from repository root."""
from pathlib import Path
import csv

def collect(label,header,expected):
    prefix=label.upper()+','
    lines=Path('run/lab',label+'.log').read_text().splitlines()
    assert any(line.startswith("LAB_RESULT "+label) for line in lines)
    rows=[line.split(',')[1:] for line in lines if line.startswith(prefix)]
    assert len(rows)==expected and all(len(r)==len(header.split()) for r in rows)
    with Path('docs/results',label+'.csv').open('w') as output:
        csv.writer(output,lineterminator='\n').writerows([header.split(),*rows])

collect('vision','radius rays rotation strategy first total slabs wrong visits ns',240)
collect('rpe','''count trial tps cores heap nonheap gc p50_ns p95_ns p99_ns max_ns frames backlog
gap50 gap95 gapMax targets falseFree free solid reused hits misses audioEvent_ns
voxel_ns hearing_ns self_ns avs_ns solid_ns void_ns unified_ns ahf_ns semantic_ns
possibility_ns delta_ns attention_ns lod_ns cache_ns''',10)
