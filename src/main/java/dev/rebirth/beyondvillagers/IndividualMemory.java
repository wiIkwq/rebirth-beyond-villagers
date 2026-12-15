package dev.rebirth.beyondvillagers;

import dev.rebirth.beyondvillagers.awake.Experience;
import dev.rebirth.beyondvillagers.awake.Communication;
import dev.rebirth.beyondvillagers.foundation.Rcm.Quantity;
import dev.rebirth.beyondvillagers.foundation.Rcm.Unit;
import dev.rebirth.beyondvillagers.awake.ObservedMotion;
import dev.rebirth.beyondvillagers.awake.ObservedMotion.*;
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
    static final String OBS_KEY=KEY+"_crossings";
    private static final byte[] CROSSINGS=GuardFile.digest().digest(ObservedMotion.RULE.getBytes(StandardCharsets.UTF_8));
    private Evidence observed;
    private final String observationError;
    private Mode observation=Mode.OFF;
    long studyNs,frames;
    Mode observation() { return observation; }
    void observation(Mode mode) { observation=Objects.requireNonNull(mode); }
    Evidence observed() { return observed; }
    String observationError() { return observationError; }

    static final String CL_KEY=KEY+"_reports";
    private static final byte[] REPORTS=GuardFile.digest().digest(Communication.RULE.getBytes(StandardCharsets.UTF_8));
    private Communication.Evidence reports=new Communication.Evidence(List.of());
    private final String reportError;
    Mode communication=Mode.OFF;
    String reportError() { return reportError; }
    Communication.Evidence reports() { return reports; }
    Communication.Reply reply(Communication.Question question,long now) {
        if(communication!=Mode.ON || mode==Mode.OFF || !error.isEmpty()) return null;
        return Communication.answer(question,memory,now);
    }
    boolean receive(Communication.Question q,Communication.Reply response,long now) {
        if(communication!=Mode.ON || !reportError.isEmpty()) return false;
        var next=reports.receive(q,response,now);
        if(next==reports) return false;
        var out=ByteBuffer.allocate(512);
        out.putInt(SCHEMA).put(REPORTS);
        put(out,memory.owner().world());
        put(out,memory.owner().id());
        out.putInt(next.entries().size());
        for(var r:next.entries()) {
            var c=r.claim();
            put(out,c.origin());
            out.putLong(c.first()).putLong(c.last()).putInt(c.support()).putLong(c.price().value())
                    .putDouble(c.spread()).putLong(r.learned());
        }
        data.putByteArray(CL_KEY,seal(out));
        reports=next;
        return true;
    }
    private static Communication.Evidence readReports(byte[] bytes,AgentId owner,long now) {
        var in=verified(bytes,owner,REPORTS,512);
        int count=in.getInt();
        if(count<1 || count>Communication.LIMIT) throw new IllegalArgumentException("size");
        var records=new ArrayList<Communication.Report>();
        for(int i=0;i<count;i++) {
            var claim=new Communication.Claim(uuid(in),in.getLong(),in.getLong(),in.getInt(),
                    new Quantity(in.getLong(),Unit.TICKS),in.getDouble());
            long learned=in.getLong();
            if(learned>now) throw new IllegalArgumentException("future");
            records.add(new Communication.Report(claim,learned));
        }
        if(in.hasRemaining()) throw new IllegalArgumentException("length");
        return new Communication.Evidence(records);
    }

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
        observed=Evidence.empty(owner);
        issue="";
        if(data.contains(OBS_KEY)) {
            try {
                if(!data.contains(OBS_KEY,Tag.TAG_BYTE_ARRAY)) throw new IllegalArgumentException("type");
                observed=readEpisodes(data.getByteArray(OBS_KEY),owner,now);
            } catch(IllegalArgumentException | java.nio.BufferUnderflowException invalid) {
                issue="invalid "+Objects.toString(invalid.getMessage(),"payload");
            }
        }
        observationError=issue;
        issue="";
        if(data.contains(CL_KEY)) {
            try {
                if(!data.contains(CL_KEY,Tag.TAG_BYTE_ARRAY)) throw new IllegalArgumentException("type");
                reports=readReports(data.getByteArray(CL_KEY),owner,now);
            } catch(IllegalArgumentException | java.nio.BufferUnderflowException invalid) {
                issue="invalid "+Objects.toString(invalid.getMessage(),"payload");
            }
        }
        reportError=issue;
    }
    boolean clockConflict() {
        return List.of(error,observationError,reportError).stream()
                .anyMatch(e->e.equals("invalid owner") || e.equals("invalid future"));
    }
    String error() { return error; }
    Memory state() { return memory; }
    void observe(AgentId id,Episode episode,long now) {
        if(observation!=Mode.ON || !observationError.isEmpty()) return;
        var next=observed.add(id,episode,now);
        if(next==observed) return;
        var out=ByteBuffer.allocate(512);
        out.putInt(SCHEMA).put(CROSSINGS);
        put(out,id.world());
        put(out,id.id());
        out.putLong(next.total());
        for(var e:next.recent())
            out.putLong(e.first()).putLong(e.last()).putInt(e.dx()).putInt(e.dz());
        data.putByteArray(OBS_KEY,seal(out));
        observed=next;
    }
    private static Evidence readEpisodes(byte[] bytes,AgentId id,long now) {
        var in=verified(bytes,id,CROSSINGS,512);
        long count=in.getLong();
        var episodes=new ArrayList<Episode>();
        for(int i=0;i<Math.min(count,ObservedMotion.LIMIT);i++)
            episodes.add(new Episode(in.getLong(),in.getLong(),in.getInt(),in.getInt()));
        var evidence=new Evidence(id,count,episodes);
        if(evidence.latest()>now) throw new IllegalArgumentException("future");
        if(count==0 || in.hasRemaining() || now-evidence.latest()<ObservedMotion.REST-1)
            throw new IllegalArgumentException("time/size");
        return evidence;
    }
    Estimate observationEstimate(long now) {
        if(observation==Mode.OFF) return Estimate.prior(Basis.OFF);
        if(!observationError.isEmpty()) return Estimate.prior(Basis.INCOMPATIBLE);
        return observed.estimate(now);
    }
    Estimate snapshot(long now,Context context) {
        var local=withoutCommunication(now,context);
        if(communication==Mode.OFF || !reportError.isEmpty() || !(Communication.needsPrice(true,local,context)
                || local.basis()==Basis.INCOMPATIBLE && context==Context.FLAT_EMPTY)) return local;
        if(observation!=Mode.OFF && observationEstimate(now).basis()==Basis.DISPUTED)
            return Estimate.prior(Basis.DISPUTED);
        var report=reports.estimate(now);
        if(report.basis()==Basis.SPARSE) return local;
        if(mode!=Mode.OFF && report.basis()==Basis.REPORTED) for(var sample:memory.recent())
            if(now-sample.tick()<=Experience.FRESH && Math.abs(sample.ticks()-report.ticks())>1)
                return Estimate.prior(Basis.DISPUTED);
        return report;
    }
    Estimate withoutCommunication(long now,Context context) {
        var own=ownEstimate(now,context);
        if(observation==Mode.OFF) return own;
        if(context!=Context.FLAT_EMPTY) return Estimate.prior(Basis.CONTEXT);
        if(own.basis()==Basis.SUPPORTED || own.basis()==Basis.DISPUTED) return own;
        var other=observationEstimate(now);
        if(other.basis()==Basis.DISPUTED) return other;
        if(other.basis()!=Basis.OBSERVED) return own.basis()==Basis.OFF?other:own;
        if(mode!=Mode.OFF) for(var sample:memory.recent())
            if(now-sample.tick()<=Experience.FRESH && Math.abs(sample.ticks()-other.ticks())>1)
                return Estimate.prior(Basis.DISPUTED);
        return other;
    }
    Estimate ownEstimate(long now,Context context) {
        if(mode==Mode.OFF) return Estimate.prior(Basis.OFF);
        if(!error.isEmpty()) return Estimate.prior(Basis.INCOMPATIBLE);
        if(context!=Context.FLAT_EMPTY) return Estimate.prior(Basis.CONTEXT);
        return memory.estimate(now);
    }
    void accept(dev.rebirth.beyondvillagers.awake.Feedback f) {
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
        return seal(out);
    }
    private static byte[] seal(ByteBuffer out) {
        var digest=GuardFile.digest();
        digest.update(out.array(),0,out.position());
        out.put(digest.digest());
        return Arrays.copyOf(out.array(),out.position());
    }
    private static ByteBuffer verified(byte[] raw,AgentId owner,byte[] expected,int maxBytes) {
        if(raw.length>maxBytes || raw.length<32) throw new IllegalArgumentException("length");
        var digest=GuardFile.digest();
        digest.update(raw,0,raw.length-32);
        if(!MessageDigest.isEqual(digest.digest(),Arrays.copyOfRange(raw,raw.length-32,raw.length)))
            throw new IllegalArgumentException("checksum");
        var in=ByteBuffer.wrap(raw,0,raw.length-32);
        int schema=in.getInt();
        var rule=new byte[32];
        in.get(rule);
        if(schema!=SCHEMA || !Arrays.equals(expected,rule))
            throw new IllegalArgumentException("schema/rule");
        if(!owner.equals(new AgentId(uuid(in),uuid(in)))) throw new IllegalArgumentException("owner");
        return in;
    }
    private static Memory decode(byte[] raw,AgentId owner,long now) {
        var in=verified(raw,owner,RULE,MAX_BYTES);
        long total=in.getLong();
        var fast=read(in);
        var slow=read(in);
        var recent=new ArrayList<Sample>();
        for(int i=0;i<Math.min(total,Experience.WINDOW);i++) recent.add(read(in));
        var m=new Memory(owner,total,recent,fast,slow);
        if(m.latest()>now) throw new IllegalArgumentException("future");
        if(in.hasRemaining()) throw new IllegalArgumentException("time/size");
        return m;
    }
}
