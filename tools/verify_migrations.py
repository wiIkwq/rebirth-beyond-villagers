"""Verify exported launcher receipts, including every saved channel and stack."""
import ast
from pathlib import Path
import re
import sys

def verify(path,include61=False):
    records={}
    for line in path.read_text().splitlines():
        match=re.fullmatch(r'(INVENTORY|MEMORY) \w+upgrade(\d+) (before|after) (\[.+?\]) (.*)',line)
        if not match:
            continue
        kind,version,phase,owner,value=match.groups()
        item=records.setdefault(version,{}).setdefault(phase,{})
        if not re.fullmatch(r'\[-?\d+, -?\d+, -?\d+, -?\d+\]',owner) or item.setdefault('owner',owner)!=owner:
            raise ValueError("identity")
        if kind=='MEMORY':
            channel,size,digest=value.split()
            if not re.fullmatch('[0-9a-f]{64}',digest) or int(size)<1 or channel in item:
                raise ValueError("array receipt")
            item[channel]=(int(size),digest)
        else:
            if 'stock' in item:
                raise ValueError("duplicate stock")
            item['stock']=ast.literal_eval(value)
    expected={'20':('oak_log',9,10,''),'21':('oak_log',9,10,''),'30':('dirt',1,2,'_crossings'),
              '40':('dirt',2,3,'_reports'),'41':('oak_log',9,10,''),'50':('',0,0,'_routes'),
              '60':('dirt',5,5,'_concepts','_supply')}
    if include61:
        expected["61"]=expected["60"]
    if set(records)!=set(expected):
        raise ValueError("versions")
    for version,(form,start,end,*channels) in expected.items():
        first,last=records[version]['before'],records[version]['after']
        for state,count in [(first,start),(last,end)]:
            stock=[{'id':'minecraft:'+form,'Count':count}] if count else []
            if state.pop('stock')!=stock:
                raise ValueError((version,"inventory"))
        keys={'rebirth_beyond_villagers_experience'+c for c in channels}
        if first!=last or set(first)!=keys|{'owner'}:
            raise ValueError((version,"identity or ledger",sorted(first),sorted(last)))
        print(version,form or 'empty',start,end,'UUID and bytes match',*(first[k][0] for k in sorted(keys)))

if __name__=='__main__':
    verify(Path(sys.argv[1]),"--include61" in sys.argv[2:])
