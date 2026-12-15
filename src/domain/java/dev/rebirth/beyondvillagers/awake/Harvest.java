package dev.rebirth.beyondvillagers.awake;

import dev.rebirth.beyondvillagers.foundation.Rcm.*;

/** A conditional prediction. It does not authorize an action. */
public record Harvest(Ref block,Ref output,Ref tool,int ticks) {
        public Harvest {
            block.require(Kind.BLOCK);
            output.require(Kind.ITEM);
            if(tool!=null) tool.require(Kind.ITEM);
            if(ticks<1) throw new IllegalArgumentException();
        }
    }
