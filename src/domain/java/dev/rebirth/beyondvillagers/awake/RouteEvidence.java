package dev.rebirth.beyondvillagers.awake;

import dev.rebirth.beyondvillagers.awake.Routes.*;
import java.util.*;

/** A bounded value projection of IndividualMemory. No global collection of findings. */
public final class RouteEvidence {
    private RouteEvidence() {}
    public static final int CAP=16, FRESH=24000;
    public enum Status { UNKNOWN, STALE, INCONCLUSIVE, CONFLICT, SUPPORTED, REFUTED }
    public record Pair(UUID study,Dependency key,int forecastA,int forecastB,Attempt first,Attempt second) {
        public Pair {
            if(first.b()==second.b() || first.end()>=second.end()-second.ticks()+1 ||
                    second.end()-first.end()>Routes.LIMIT || forecastA<=0 || forecastB<=0 ||
                    forecastA>216 || forecastB>216 || key.a()<=0 || key.b()<=0 || key.a()==key.b() ||
                    !(key.width()>0 && key.width()<=1 && key.height()>0 && key.height()<=2))
                throw new IllegalArgumentException("invalid pair");
        }
        public int gain() { return (first.b()?-1:1)*(first.ticks()-second.ticks()); }
    }
    public record Claim(Status status,int count,int meanA,int meanB) {
        public boolean resolved() { return status==Status.SUPPORTED || status==Status.REFUTED; }
    }
    public static List<Pair> series(UUID study,Design d,List<Attempt> attempts) {
        if(attempts.size()!=4 && attempts.size()!=8) throw new IllegalArgumentException("incomplete series");
        var result=new ArrayList<Pair>();
        for(int i=0;i<attempts.size();i+=2) {
            if(attempts.get(i).b()!=(i%4==2)) throw new IllegalArgumentException("order");
            result.add(new Pair(study,Routes.dependency(d),d.a().ticks(),d.b().ticks(),attempts.get(i),attempts.get(i+1)));
        }
        return List.copyOf(result);
    }
    public record Book(List<Pair> pairs) {
        public Book {
            pairs=List.copyOf(pairs);
            if(pairs.size()>CAP) throw new IllegalArgumentException("capacity");
            var ids=new HashSet<UUID>();
            long last=-1;
            for(var pair:pairs) for(var trial:List.of(pair.first,pair.second)) {
                if(!ids.add(trial.id()) || trial.end()-trial.ticks()<last) throw new IllegalArgumentException("attempt");
                for(var operation:trial.operations()) if(!ids.add(operation)) throw new IllegalArgumentException("duplicate");
                last=trial.end();
            }
        }
        public Book append(List<Pair> batch,long now) {
            var next=new ArrayList<Pair>();
            for(var p:pairs) if(now-p.first.end()<=FRESH) next.add(p);
            if(next.size()+batch.size()>CAP) return this;
            for(var p:batch) if(p.second.end()>now || now-p.first.end()>FRESH ||
                    pairs.stream().anyMatch(old->old.study.equals(p.study))) return this;
            next.addAll(batch);
            return new Book(next);
        }
        public Claim claim(Dependency key,long now) {
            int win=0,lose=0,n=0,a=0,b=0;
            boolean stale=false;
            for(var pair:pairs) {
                if(!pair.key.equals(key)) continue;
                if(pair.second.end()>now || now-pair.first.end()>FRESH) { stale=true; continue; }
                int order=pair.first.b()?2:1;
                if(pair.gain()>=Routes.MIN_GAIN) win|=order;
                if(pair.gain()<=-Routes.MIN_GAIN) lose|=order;
                a+=(pair.first.b()?pair.second:pair.first).ticks();
                b+=(pair.first.b()?pair.first:pair.second).ticks();
                n++;
            }
            if(n==0) return new Claim(stale?Status.STALE:Status.UNKNOWN,0,0,0);
            var status=win*lose!=0?Status.CONFLICT:win==3 && a-b>=n*Routes.MIN_GAIN?Status.SUPPORTED:
                    lose==3 && b-a>=n*Routes.MIN_GAIN?Status.REFUTED:Status.INCONCLUSIVE;
            return new Claim(status,n,Math.round((float)a/n),Math.round((float)b/n));
        }
    }
}
