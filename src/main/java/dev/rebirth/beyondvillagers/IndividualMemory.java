package dev.rebirth.beyondvillagers;

import dev.rebirth.beyondvillagers.awake.Experience;
import dev.rebirth.beyondvillagers.awake.Experience.*;
import dev.rebirth.beyondvillagers.foundation.Identity.AgentId;
import net.minecraft.nbt.*;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.*;

/** Server-owned resident state. Replace the entire NBT projection on a confirmed sample. */
final class IndividualMemory {
    static final String KEY=RebirthBeyondVillagers.ID+"_experience";
    private static final int SCHEMA=1, MAX_BYTES=1024;
    private static final byte[] RULE=GuardFile.digest().digest(Experience.RULE.getBytes(StandardCharsets.UTF_8));
    private final CompoundTag data;
    private Memory memory;
    private final String error;
    Mode mode=Mode.OFF;

    IndividualMemory(CompoundTag data,AgentId owner,long now) {
        this.data=data;
        memory=Memory.empty(owner);
        String issue="";
        if(data.contains(KEY)) {
            try {
                if(!data.contains(KEY,Tag.TAG_BYTE_ARRAY)) throw new IllegalArgumentException("type");
                memory=decode(data.getByteArray(KEY),owner,now);
            } catch(IllegalArgumentException | java.nio.BufferUnderflowException invalid) {
                issue="invalid "+Objects.toString(invalid.getMessage(),"payload");
            }
        }
        error=issue;
    }
    String error() { return error; }
    Memory state() { return memory; }
    Estimate snapshot(long now,Context context) {
        if(!error.isEmpty()) return Estimate.prior(Basis.INCOMPATIBLE);
        if(mode==Mode.OFF) return Estimate.prior(Basis.OFF);
        if(context!=Context.FLAT_EMPTY) return Estimate.prior(Basis.CONTEXT);
        return memory.estimate(now);
    }
    void accept(Awakening.Feedback f) {
        if(mode!=Mode.ON || !error.isEmpty() || !Experience.RULE.equals(f.semantics())
                || !Experience.eligible(f.step().action(),f.context(),f.execution(),f.result(),f.uninterrupted())) return;
        var next=memory.observe(f.agent(),new Sample(f.operation(),f.goal(),f.plan(),f.tick(),f.prediction(),f.ticks()));
        if(next==memory) return;
        data.putByteArray(KEY,encode(next));
        memory=next;
    }
    private static void put(ByteBuffer out,UUID id) {
        out.putLong(id.getMostSignificantBits()).putLong(id.getLeastSignificantBits());
    }
    private static UUID uuid(ByteBuffer in) { return new UUID(in.getLong(),in.getLong()); }
    private static void write(ByteBuffer out,Sample s) {
        put(out,s.operation());
        put(out,s.goal());
        out.putInt(s.plan()).putLong(s.tick()).putInt(s.forecast()).putInt(s.ticks());
    }
    private static Sample read(ByteBuffer in) {
        return new Sample(uuid(in),uuid(in),in.getInt(),in.getLong(),in.getInt(),in.getInt());
    }
    private static byte[] encode(Memory m) {
        var out=ByteBuffer.allocate(MAX_BYTES);
        out.putInt(SCHEMA).put(RULE);
        put(out,m.owner().world());
        put(out,m.owner().id());
        out.putLong(m.total());
        write(out,m.fastest());
        write(out,m.slowest());
        for(var s:m.recent()) write(out,s);
        var digest=GuardFile.digest();
        digest.update(out.array(),0,out.position());
        out.put(digest.digest());
        return Arrays.copyOf(out.array(),out.position());
    }
    private static Memory decode(byte[] raw,AgentId owner,long now) {
        if(raw.length>MAX_BYTES || raw.length<32) throw new IllegalArgumentException("length");
        var digest=GuardFile.digest();
        digest.update(raw,0,raw.length-32);
        if(!MessageDigest.isEqual(digest.digest(),Arrays.copyOfRange(raw,raw.length-32,raw.length)))
            throw new IllegalArgumentException("checksum");
        var in=ByteBuffer.wrap(raw,0,raw.length-32);
        int schema=in.getInt();
        var rule=new byte[32];
        in.get(rule);
        if(schema!=SCHEMA || !Arrays.equals(RULE,rule))
            throw new IllegalArgumentException("schema/rule");
        if(!owner.equals(new AgentId(uuid(in),uuid(in)))) throw new IllegalArgumentException("owner");
        long total=in.getLong();
        var fast=read(in);
        var slow=read(in);
        var recent=new ArrayList<Sample>();
        for(int i=0;i<Math.min(total,Experience.WINDOW);i++) recent.add(read(in));
        var m=new Memory(owner,total,recent,fast,slow);
        if(in.hasRemaining() || m.latest()>now) throw new IllegalArgumentException("time/size");
        return m;
    }
}
