package dev.rebirth.beyondvillagers.awake;

import dev.rebirth.beyondvillagers.awake.Actions.*;
import dev.rebirth.beyondvillagers.foundation.Identity;
import dev.rebirth.beyondvillagers.foundation.Rcm.Ref;
import java.util.UUID;

/** Value-only evidence for one server-verified attempt. */
public record Feedback(Identity.AgentId agent,UUID goal,int plan,UUID operation,Step step,Ref hand,
                    Experience.Context context,boolean uninterrupted,String semantics,int baseline,int prediction,
                    long planLatency,int guardWait,int ticks,double distance,State execution,
                    ActionResult result,int delta,boolean achieved,long tick,long revision) {}
