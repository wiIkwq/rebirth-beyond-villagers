"""Extract a complete paired GameTest matrix. A failed historical control is explicit."""
from pathlib import Path
from itertools import product
import csv
import sys

def extract(path, baseline):
    log=Path(path).read_text()
    if baseline:
        assert "hiddencrowd failed! hidden crowd mismatches: 40" in log
    else:
        assert "required tests passed" in log
    rows=[s.split(',')[1:] for s in log.splitlines() if s.startswith('BOUNDARY,')]
    expected=set(product(['0','16','32','64','128'],['0','1','2'],['false','true'],['0','1','2','3']))
    assert len(rows)==len(expected) and {tuple(row[:4]) for row in rows}==expected
    assert all(len(row)==13 for row in rows)
    for row in rows:
        open_view=row[3]!='2'
        assert (row[4]=='true')==open_view
        if not baseline:
            assert row[5]==row[4] and int(row[6])==int(open_view)
            assert row[8]==str(row[3]=='1').lower()
            assert row[9]==('20' if row[3]=='0' else '3')
            assert row[7]=='true' and row[10:]==['true']*3
    print(path,len(rows),'samples, missed',sum(r[4:6]==['true','false'] for r in rows),
          'false positives',sum(r[4:6]==['false','true'] for r in rows),
          'unequal outputs',sum(r[-1]!='true' for r in rows))
    return rows

if __name__=='__main__':
    output=Path('docs/results/004')
    output.mkdir(exist_ok=True)
    for name,path in [('after','build/check.log')]+([('before',sys.argv[1])] if len(sys.argv)>1 else []):
        rows=extract(path,name=='before')
        with (output/(name+'.csv')).open('w') as data:
            csv.writer(data,lineterminator='\n').writerows([
                'hidden,order,moving,step,open,seen,sightings,same_view,urgent,due,same_plan,same_geometry,same_result'.split(','),
                *rows])
