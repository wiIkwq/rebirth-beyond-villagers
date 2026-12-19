package dev.rebirth.beyondvillagers;

import dev.rebirth.beyondvillagers.awake.Experience;
import dev.rebirth.beyondvillagers.awake.Routes;
import dev.rebirth.beyondvillagers.awake.Acquisition.Book;
import dev.rebirth.beyondvillagers.awake.Acquisition.Fact;
import dev.rebirth.beyondvillagers.awake.Acquisition.Outcome;
import dev.rebirth.beyondvillagers.awake.Acquisition;
import dev.rebirth.beyondvillagers.foundation.Rcm.Ref;
import dev.rebirth.beyondvillagers.foundation.Rcm.Kind;
import dev.rebirth.beyondvillagers.awake.RouteEvidence;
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
        concepts=new Ledger("_concepts",owner,now);
        supply=new Ledger("_supply",owner,now);
        loadRoutes(owner,now);
        if(data.contains(CHECK_KEY)) try {
            var in=verified(data.getByteArray(CHECK_KEY),owner,CHECK_RULE,2048);
            int n=in.getInt();
            if(n<1 || n>RouteEvidence.CAP) throw new IllegalArgumentException("count");
            for(int i=0;i<n;i++) {
                var key=new Routes.Dependency(in.getLong(),in.getLong(),in.getDouble(),in.getDouble());
                var anomaly=new Anomaly(uuid(in),in.getInt(),in.getLong());
                if(anomaly.at<0 || anomaly.at>now || anomaly.ticks<1 || anomalies.put(key,anomaly)!=null)
                    throw new IllegalArgumentException("anomaly");
            }
            if(in.hasRemaining()) throw new IllegalArgumentException("tail");
        } catch(IllegalArgumentException | java.nio.BufferUnderflowException ex) {
            routeError="invalid revalidation";
        }
    }
    Experience.Mode concept=Mode.OFF;
    final Ledger supply,concepts;
    // Channel-specific seals keep independent OFF and FROZEN projections byte-stable.
    final class Ledger {
        final String key;
        final byte[] signature;
        Book book=Book.EMPTY;
        String error="";
        Ledger(String suffix,AgentId owner,long now) {
            key=KEY+suffix;
            signature=GuardFile.digest().digest((Acquisition.RULE+suffix).getBytes(StandardCharsets.UTF_8));
            if(!data.contains(key)) return;
            try {
                var in=verified(data.getByteArray(key),owner,signature,32768);
                int size=in.getInt();
                var contexts=new ArrayList<Acquisition.Context>();
                if(size==PACKED) {
                    size=in.getInt();
                    int n=in.getInt();
                    if(n<1 || n>Acquisition.LIMIT || size<=Acquisition.LIMIT || size>Acquisition.MAX_FACTS)
                        throw new IllegalArgumentException("dictionary");
                    for(int i=0;i<n;i++) contexts.add(readContext(in));
                } else if(size<1 || size>Acquisition.LIMIT) throw new IllegalArgumentException("capacity");
                var all=new ArrayList<Fact>();
                for(int i=0;i<size;i++) {
                    var goal=uuid(in);
                    var study=flag(in)?uuid(in):null;
                    var trial=uuid(in);
                    var operation=uuid(in);
                    var broken=flag(in)?uuid(in):null;
                    var context=contexts.isEmpty()?readContext(in):contexts.get(in.get());
                    var fact=new Fact(goal,study,trial,operation,broken,context,flag(in),in.getInt(),in.getInt(),
                            in.getInt(),in.getInt(),in.getInt(),in.getInt(),in.getLong(),in.getLong(),Outcome.values()[in.get()]);
                    if(fact.at()>now) throw new IllegalArgumentException("future");
                    all.add(fact);
                }
                if(in.hasRemaining()) throw new IllegalArgumentException("tail");
                book=new Book(all);
            } catch(IllegalArgumentException | java.nio.BufferUnderflowException | IndexOutOfBoundsException ex) {
                error="invalid "+Objects.toString(ex.getMessage(),"ledger");
            }
        }
        private static boolean flag(ByteBuffer in) {
            int v=in.get();
            if(v!=0 && v!=1) throw new IllegalArgumentException("flag");
            return v==1;
        }
        private static Ref ref(ByteBuffer in,Kind kind) {
            int n=in.getShort();
            if(n<1 || n>256) throw new IllegalArgumentException("key");
            var bytes=new byte[n];
            in.get(bytes);
            return new Ref(kind,new String(bytes,StandardCharsets.US_ASCII));
        }
        private static final int PACKED=0x41435132; // ACQ2
        private static Acquisition.Context readContext(ByteBuffer in) {
            return new Acquisition.Context(ref(in,Kind.ITEM),ref(in,Kind.BLOCK),in.getInt());
        }
        private static void context(ByteBuffer out,Acquisition.Context c) {
            for(var r:List.of(c.output(),c.block())) {
                var bytes=r.key().getBytes(StandardCharsets.US_ASCII);
                if(bytes.length>256) throw new IllegalArgumentException("key");
                out.putShort((short)bytes.length).put(bytes);
            }
            out.putInt(c.breakTicks());
        }
        boolean record(List<Fact> batch) {
            if(!error.isEmpty() || (this==concepts?concept:experimental)!=Mode.ON) return false;
            var next=book.append(batch);
            if(next==book) return false;
            try { data.putByteArray(key,encode(next)); }
            catch(java.nio.BufferOverflowException | IllegalArgumentException full) { return false; }
            book=next;
            return true;
        }
        private byte[] encode(Book next) {
            var out=ByteBuffer.allocate(32768);
            out.putInt(SCHEMA).put(signature);
            put(out,memory.owner().world());
            put(out,memory.owner().id());
            var dictionary=new LinkedHashMap<Acquisition.Context,Integer>();
            if(next.facts().size()>Acquisition.LIMIT) {
                for(var f:next.facts()) dictionary.computeIfAbsent(f.context(),k->dictionary.size());
                out.putInt(PACKED).putInt(next.facts().size()).putInt(dictionary.size());
                dictionary.keySet().forEach(c->context(out,c));
            } else out.putInt(next.facts().size());
            for(var f:next.facts()) {
                put(out,f.goal());
                out.put((byte)(f.study()==null?0:1));
                if(f.study()!=null) put(out,f.study());
                put(out,f.attempt());
                put(out,f.operation());
                out.put((byte)(f.broken()==null?0:1));
                if(f.broken()!=null) put(out,f.broken());
                if(dictionary.isEmpty()) context(out,f.context());
                else out.put(dictionary.get(f.context()).byteValue());
                out.put((byte)(f.mined()?1:0))
                    .putInt(f.span()).putInt(f.forecast()).putInt(f.handling()).putInt(f.movement())
                    .putInt(f.guard()).putInt(f.delta()).putLong(f.at()).putLong(f.revision()).put((byte)f.outcome().ordinal());
            }
            return seal(out);
        }
    }
    private static final String CHECK_KEY=KEY+"_route_checks";
    private static final byte[] CHECK_RULE=GuardFile.digest().digest(("checks/1 "+Routes.RULE).getBytes(StandardCharsets.UTF_8));
    private record Anomaly(UUID operation,int ticks,long at) {}
    private final Map<Routes.Dependency,Anomaly> anomalies=new LinkedHashMap<>();
    boolean disputed(Routes.Dependency key) {
        return !routeError.isEmpty() || anomalies.size()>=RouteEvidence.CAP || anomalies.containsKey(key);
    }
    RouteEvidence.Book applicableRoutes() {
        if(!routeError.isEmpty()) return null;
        if(anomalies.isEmpty()) return routes;
        return new RouteEvidence.Book(routes.pairs().stream().filter(p->!disputed(p.key())).toList());
    }
    boolean checkRoute(Routes.Dependency key,UUID operation,int ticks,long now) {
        if(experimental!=Mode.ON || disputed(key)) return false;
        var range=routes.pairs().stream().filter(p->p.key().equals(key) && now-p.first().end()<=RouteEvidence.FRESH)
                .mapToInt(p->(p.first().b()?p.first():p.second()).ticks()).summaryStatistics();
        if(range.getCount()<2 || ticks>range.getMin()-Routes.MIN_GAIN && ticks<range.getMax()+Routes.MIN_GAIN) return false;
        anomalies.put(key,new Anomaly(operation,ticks,now));
        var out=ByteBuffer.allocate(2048);
        out.putInt(SCHEMA).put(CHECK_RULE);
        put(out,memory.owner().world());
        put(out,memory.owner().id());
        out.putInt(anomalies.size());
        anomalies.forEach((k,v)->{
            out.putLong(k.a()).putLong(k.b()).putDouble(k.width()).putDouble(k.height());
            put(out,v.operation);
            out.putInt(v.ticks).putLong(v.at);
        });
        data.putByteArray(CHECK_KEY,seal(out));
        return true;
    }
    static final String ROUTE_KEY=KEY+"_routes";
    private static final byte[] ROUTES=GuardFile.digest().digest(Routes.RULE.getBytes(StandardCharsets.UTF_8));
    private static final int ROUTE_LIMIT=16384;
    private RouteEvidence.Book routes=new RouteEvidence.Book(List.of());
    private String routeError="";
    Experience.Mode experimental=Mode.OFF;
    RouteEvidence.Book routes() { return routes; }
    String routeError() { return routeError; }

    private static void writeTrial(ByteBuffer out,Routes.Attempt a) {
        put(out,a.id());
        out.putInt(a.ticks()).putLong(a.end()).putDouble(a.distance()).putInt(a.operations().size());
        for(var id:a.operations()) put(out,id);
    }
    private static Routes.Attempt trial(ByteBuffer in,boolean b) {
        var id=uuid(in);
        int ticks=in.getInt();
        long end=in.getLong();
        double distance=in.getDouble();
        int count=in.getInt();
        if(count<1 || count>6) throw new IllegalArgumentException("operations");
        List<UUID> ids=new ArrayList<>();
        for(int i=0;i<count;i++) ids.add(uuid(in));
        return new Routes.Attempt(id,b,ids,ticks,distance,end);
    }
    private void loadRoutes(AgentId owner,long now) {
        if(!data.contains(ROUTE_KEY)) return;
        try {
            var in=verified(data.getByteArray(ROUTE_KEY),owner,ROUTES,ROUTE_LIMIT);
            int count=in.getInt();
            if(count<1 || count>RouteEvidence.CAP) throw new IllegalArgumentException("count");
            List<RouteEvidence.Pair> pairs=new ArrayList<>();
            for(int i=0;i<count;i++) {
                var study=uuid(in);
                var key=new Routes.Dependency(in.getLong(),in.getLong(),in.getDouble(),in.getDouble());
                int a=in.getInt(),b=in.getInt();
                byte order=in.get();
                if(order<0 || order>1) throw new IllegalArgumentException("order");
                var pair=new RouteEvidence.Pair(study,key,a,b,trial(in,order==1),trial(in,order==0));
                if(pair.second().end()>now) throw new IllegalArgumentException("future");
                pairs.add(pair);
            }
            if(in.hasRemaining()) throw new IllegalArgumentException("tail");
            routes=new RouteEvidence.Book(pairs);
        } catch(IllegalArgumentException | java.nio.BufferUnderflowException e) {
            routeError="invalid "+Objects.toString(e.getMessage(),"payload");
        }
    }
    boolean remember(List<RouteEvidence.Pair> batch,long now) {
        if(experimental!=Mode.ON || !routeError.isEmpty() || batch.isEmpty()) return false;
        var next=routes.append(batch,now);
        if(next==routes) return false;
        var out=ByteBuffer.allocate(ROUTE_LIMIT);
        out.putInt(SCHEMA).put(ROUTES);
        put(out,memory.owner().world());
        put(out,memory.owner().id());
        out.putInt(next.pairs().size());
        for(var pair:next.pairs()) {
            put(out,pair.study());
            var k=pair.key();
            out.putLong(k.a()).putLong(k.b()).putDouble(k.width()).putDouble(k.height());
            out.putInt(pair.forecastA()).putInt(pair.forecastB()).put((byte)(pair.first().b()?1:0));
            writeTrial(out,pair.first());
            writeTrial(out,pair.second());
        }
        data.putByteArray(ROUTE_KEY,seal(out));
        routes=next;
        return true;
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
