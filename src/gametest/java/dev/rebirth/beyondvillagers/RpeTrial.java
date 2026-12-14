package dev.rebirth.beyondvillagers;

import java.util.*;
import java.lang.management.ManagementFactory;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.sounds.*;

final class RpeTrial {
    static final int[] SIZES={1,10,50,100,500};
    static final int WINDOW=120;
    static final List<Residents> actors=new ArrayList<>();
    static final long[] ms=new long[WINDOW],cost=new long[14];
    static final Set<Residents> seen=new HashSet<>();
    static final List<Long> latency=new ArrayList<>();
    static int n,round,phase,waiting,views,hits,wrong,local,free,solids;
    static long cpu,gc,start,hearing,worker,serverTime,rays,shapes,stale,rejected,cancel,packet,projection,graphs;
    static int maxFast,queue,oldest,peakCells,records,maxDelay;
    static final boolean moving=Lab.mode.equals("motion");
    static void tick(ServerLevel level,int t) {
        if(t==1) System.out.println("LAB_PID "+ProcessHandle.current().pid());
        if(t==1) for(int x=99;x<=101;x++) for(int z=99;z<=101;z++) level.setChunkForced(x,z,true);
        if(t<20) return;
        int count=SIZES[n];
        if(moving && !actors.isEmpty()) {
            var v=actors.get(0).body;
            v.setPos(1585.5+Math.sin(t*.28)*.18,-60,1585.5);
            if(t%10==0) level.setBlockAndUpdate(new BlockPos(1585,-59,1583),
                    (t%20==0?Blocks.OAK_FENCE:Blocks.AIR).defaultBlockState());
        }
        if(phase==0) {
            for(int i=actors.size();i<count;i++) {
                var v=EntityType.VILLAGER.create(level);
                v.moveTo(1585.5+2*(i%23),-60,1585.5+2*(i/23),0,0);
                Lab.require(level.addFreshEntity(v),"villager");
                var a=Residents.enable(v);
                Lab.require(a!=null,"activation");
                actors.add(a);
                level.setBlockAndUpdate(v.blockPosition().above().east(),Blocks.STONE.defaultBlockState());
            }
        }
        int step=phase-(count==500?125:42);
        if(step==0) {
            start=System.nanoTime();
            cpu=LoadTrial.cpu.getProcessCpuTime();
            gc=LoadTrial.collections();
            worker=serverTime=rays=shapes=packet=projection=graphs=0;
            maxFast=queue=oldest=peakCells=records=maxDelay=0;
            stale=actors.stream().mapToLong(a->a.perception.stale).sum();
            rejected=actors.stream().mapToLong(a->a.perception.rejected).sum();
            cancel=Residents.cancelled;
            waiting=views=hits=wrong=local=free=solids=0;
            hearing=0;
            seen.clear();
            latency.clear();
            Arrays.fill(cost,0);
        }
        if(step>=0 && step<WINDOW) {
            long audio=0;
            if(step%20==0) {
                long begin=System.nanoTime();
                level.playSound(null,actors.get(0).body.blockPosition(),SoundEvents.BELL_BLOCK,SoundSource.BLOCKS,2,1);
                audio=System.nanoTime()-begin;
                hearing+=audio;
            }
            ms[step]=level.getServer().tickTimes[t%100]+Residents.elapsed+audio;
            serverTime+=Residents.elapsed;
            queue=Math.max(queue,Residents.jobs.size());
            peakCells=Math.max(peakCells,Residents.jobs.reserved());
            oldest=Math.max(oldest,(int)Residents.jobs.oldest(WorldClock.of(level.getServer()).tick().value()));
            waiting=Math.max(waiting,Residents.backlog);
            long tick=WorldClock.of(level.getServer()).tick().value();
            for(var a:actors) {
                var p=a.perception;
                if(p.criticalAt==tick) maxFast=Math.max(maxFast,(int)p.criticalGap);
                if(p.frame==null || p.published!=tick) continue;
                worker+=p.workerNs;
                rays+=p.frame.scan().raysStarted();
                shapes+=p.frame.scan().intersections();
                maxDelay=Math.max(maxDelay,(int)(tick-p.frame.self().tick().value()));
                records=Math.max(records,p.delta.past().size()+p.structures.records().size());
                graphs+=p.ns[3]+p.ns[4]+p.ns[5]+p.ns[6]+p.ns[7];
                if(moving && a==actors.get(0)) {
                    long mark=System.nanoTime();
                    var buf=new net.minecraft.network.FriendlyByteBuf(io.netty.buffer.Unpooled.buffer());
                    try {
                        DebugFrame.encode(DebugFrame.project(a),buf);
                        packet+=buf.readableBytes();
                    } finally { buf.release(); }
                    projection+=System.nanoTime()-mark;
                }
                seen.add(a);
                latency.add(p.age);
                views++;
                local+=p.frame.scan().visits();
                for(int j=0;j<14;j++) cost[j]+=p.ns[j];
                var g=p.frame.geometry().space();
                free+=g.air().regions().size();
                solids+=g.solid().fragments().membership().size();
                var marker=VoxelSensor.cell(a.body.blockPosition().above().east());
                if(g.solid().fragments().membership().containsKey(marker)) hits++;
                if(g.air().regions().containsKey(marker)) wrong++;
            }
        }
        phase++;
        if(step!=WINDOW) return;
        long duration=System.nanoTime()-start;
        var memory=ManagementFactory.getMemoryMXBean();
        Lab.require(wrong==0 && views>0 && Residents.active.size()==count,"active "+Residents.active.size()+" observed "+seen.size()+"/"+count+" wrong "+wrong);
        Arrays.sort(ms); Collections.sort(latency);
        System.out.printf(Locale.ROOT,"RPE,%d,%d,%.3f,%.4f,%d,%d,%d,%d,%d,%d,%d,%d,%d,%d,%d,%d,%d,%d,%d,%d,%d,%d,%d,%d",
            count,round+1,WINDOW*1e9/duration,(LoadTrial.cpu.getProcessCpuTime()-cpu)/(double)duration,
            memory.getHeapMemoryUsage().getUsed(),memory.getNonHeapMemoryUsage().getUsed(),LoadTrial.collections()-gc,
            ms[59],ms[113],ms[118],ms[119],views,waiting,latency.get(views/2),latency.get(views*95/100),
            latency.get(views-1),hits,wrong,free,solids,local,rays,shapes,hearing);
        for(long ns:cost) System.out.print(","+ns);
        System.out.printf(",%d,%d,%d,%d,%d,%d,%d,%d,%d,%d,%d,%d,%d,%d,%d%n",worker,serverTime,
            maxFast,queue,oldest,peakCells,records,maxDelay,count-seen.size(),
            actors.stream().mapToLong(a->a.perception.stale).sum()-stale,
            actors.stream().mapToLong(a->a.perception.rejected).sum()-rejected,
            Residents.cancelled-cancel,projection,packet,graphs);
        phase=0;
        if(++round==2) {
            round=0;
            if(++n==SIZES.length) Lab.finish(level,"rpe complete");
        }
    }
}
