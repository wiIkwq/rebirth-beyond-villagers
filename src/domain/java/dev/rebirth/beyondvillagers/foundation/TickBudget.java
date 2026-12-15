package dev.rebirth.beyondvillagers.foundation;

/** Logical quotas with hysteresis. Server checks time between atomic work units. */
public final class TickBudget {
    private int pressure,good;
    private double unitNs=400000;
    public record Limits(int critical,int structural,int rays,int radius,long nanos,int pressure) {}
    public Limits next(int population,double mspt,double tps,double cpu,double heap,
                       long lastNs,int served,int queued,int busy,long wait,long lag) {
        return next(population,mspt,tps,cpu,heap,lastNs,served,queued,busy,wait,lag,lastNs);
    }
    public Limits next(int population,double mspt,double tps,double cpu,double heap,
                       long lastNs,int served,int queued,int busy,long wait,long lag,long structuralNs) {
        if(served>0) unitNs=unitNs*.8+.2*Math.min(3000000,structuralNs/(double)served);
        boolean hot=mspt>40 || tps<17 || cpu>.90 || heap>.88 || lastNs>12000000 ||
                wait>5 || queued>=24 || (busy>=2 && queued>12);
        if(hot) { pressure=Math.min(3,pressure+1); good=0; }
        else if(++good>=12) { pressure=Math.max(0,pressure-1); good=0; }
        int tier=Math.max(pressure,population>100?2:population>12?1:0);
        long ns=(8-2*pressure)*1000000L;
        int structural=Math.max(1,Math.min(24,(int)(ns/Math.max(100000,unitNs))+(lag>20?2:0)));
        return new Limits(Math.max(8,64>>pressure),structural,
                switch(tier) {case 0->256;case 1->160;case 2->96;default->64;},
                tier==0?15:tier==1?10:5,ns,pressure);
    }
}
