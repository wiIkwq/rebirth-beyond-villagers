package dev.rebirth.beyondvillagers;

import dev.rebirth.beyondvillagers.foundation.Rcm.*;

/** One opt-in obligation per resident. Priority is a safety gate, then normalized shortage. */
final class Demand {
    final Ref item;
    final int low,target;
    final BodyAction.Area area;
    long next;
    int generated;
    double shortage;
    Demand(BodyAction.Area area,Ref item,int low,int target) {
        item.require(Kind.ITEM);
        if(low<1 || low>target || target>64) throw new IllegalArgumentException();
        this.area=area;
        this.item=item;
        this.low=low;
        this.target=target;
    }
    void evaluate(Residents a,long tick) {
        if(tick<next) return;
        next=tick+20;
        if(!area.permits(a.body,a.body.blockPosition())) {
            a.cancelGoal();
            return;
        }
        if(a.body.getHealth()<=4 || a.body.isOnFire()) return;
        if(a.mind!=null && a.mind.phase!=Awakening.Phase.COMPLETED) return;
        int stock=0;
        var bag=a.body.getInventory();
        for(int i=0;i<bag.getContainerSize();i++) if(BodyAction.matches(bag.getItem(i),item))
            stock+=bag.getItem(i).getCount();
        shortage=Math.max(0,target-stock)/(double)target;
        if(stock>=low || shortage==0) return;
        a.mind=new Awakening(a,area,item,target);
        generated++;
    }
}
