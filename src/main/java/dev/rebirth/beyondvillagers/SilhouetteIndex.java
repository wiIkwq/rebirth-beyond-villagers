package dev.rebirth.beyondvillagers;

import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import java.util.*;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.*;
import net.minecraftforge.event.entity.living.LivingEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * Server-only broad phase. Each quarter-block optical sample has its own allowance, including occluded blocks.
 * Never trade unused slots between cells. Only the sensor can turn a candidate into evidence.
 */
@Mod.EventBusSubscriber(modid=RebirthBeyondVillagers.ID)
public final class SilhouetteIndex {
    private static final Map<ServerLevel,SilhouetteIndex> levels=new IdentityHashMap<>();
    private static final int PER_POINT=4, ITEM_REFRESH=256;
    // Sparse groups of 4³ cells avoid probing thousands of empty positions per scan.
    private final Long2ObjectOpenHashMap<Map<BlockPos,LinkedHashSet<Entity>>> groups=new Long2ObjectOpenHashMap<>();
    private final Map<Entity,BlockPos> positions=new IdentityHashMap<>();
    // Forge posts the join event before final acceptance (duplicate UUID, cancellation).
    private final LinkedHashSet<Entity> joining=new LinkedHashSet<>();
    private final LinkedHashSet<ItemEntity> items=new LinkedHashSet<>();

    private static long group(BlockPos p) {
        return BlockPos.asLong(p.getX()>>4,p.getY()>>4,p.getZ()>>4);
    }

    static BlockPos anchor(Entity e) {
        var c=e.getBoundingBox().getCenter();
        return BlockPos.containing(Math.nextDown(c.x*4),Math.nextDown(c.y*4),Math.nextDown(c.z*4));
    }

    private void update(Entity e) {
        var old=positions.get(e);
        // Maintain eligibility at join/refresh, before any quota is allocated.
        var k=anchor(e);
        if(e.isSpectator() || e.isInvisible() || !e.isAlive() ||
                !e.getBoundingBox().contains(net.minecraft.world.phys.Vec3.atCenterOf(k).scale(.25))) {
            if(old!=null) { unlink(e,old); positions.remove(e); }
            return;
        }
        if(k.equals(old)) return;
        if(old!=null) unlink(e,old);
        positions.put(e,k);
        groups.computeIfAbsent(group(k),ignored->new LinkedHashMap<>())
                .computeIfAbsent(k,ignored->new LinkedHashSet<>()).add(e);
    }

    private void unlink(Entity e,BlockPos k) {
        var cells=groups.get(group(k));
        var bucket=cells.get(k);
        bucket.remove(e);
        if(bucket.isEmpty()) cells.remove(k);
        if(cells.isEmpty()) groups.remove(group(k));
    }

    @SubscribeEvent(priority=net.minecraftforge.eventbus.api.EventPriority.LOWEST)
    public static void join(EntityJoinLevelEvent event) {
        if(!(event.getLevel() instanceof ServerLevel l) || !l.getServer().isSameThread()) return;
        var e=event.getEntity();
        if(!(e instanceof LivingEntity || e instanceof ItemEntity)) return;
        var index=levels.computeIfAbsent(l,ignored->new SilhouetteIndex());
        index.update(e);
        index.joining.add(e);
        if(e instanceof ItemEntity item) index.items.add(item);
    }

    @SubscribeEvent public static void living(LivingEvent.LivingTickEvent event) {
        var e=event.getEntity();
        if(!(e.level() instanceof ServerLevel l) || !l.getServer().isSameThread()) return;
        var index=levels.get(l);
        if(index!=null && e.isAddedToWorld() && e.isAlive()) index.update(e);
    }

    // Item entities have no LivingTickEvent. Limit maintenance even during mass drops.
    @SubscribeEvent public static void refresh(TickEvent.LevelTickEvent event) {
        if(event.phase!=TickEvent.Phase.END || !(event.level instanceof ServerLevel l)) return;
        var index=levels.get(l);
        if(index==null) return;
        for(int i=0;i<256 && !index.joining.isEmpty();i++) {
            var it=index.joining.iterator();
            var candidate=it.next();
            it.remove();
            if(!candidate.isAddedToWorld() || candidate.level()!=l) index.remove(candidate);
        }
        int count=Math.min(ITEM_REFRESH,index.items.size());
        for(int i=0;i<count;i++) {
            var it=index.items.iterator();
            var e=it.next();
            it.remove();
            index.update(e);
            index.items.add(e);
        }
    }

    @SubscribeEvent public static void leave(EntityLeaveLevelEvent event) {
        if(!(event.getLevel() instanceof ServerLevel l)) return;
        var index=levels.get(l);
        if(index!=null) index.remove(event.getEntity());
    }

    private void remove(Entity e) {
        joining.remove(e);
        var old=positions.remove(e);
        if(old!=null) unlink(e,old);
        if(e instanceof ItemEntity item) items.remove(item);
    }

    @SubscribeEvent public static void unload(LevelEvent.Unload event) {
        if(event.getLevel() instanceof ServerLevel l) levels.remove(l);
    }
    @SubscribeEvent public static void stop(ServerStoppedEvent event) { levels.clear(); }

    // Only pose, radius and sampling phase choose the search cells. All inner cells
    // are eligible. The outer shell is partitioned across 16 deterministic phases.
    static void candidates(ServerLevel l,BlockPos origin,int radius,long phase,Consumer<Entity> accept) {
        if(!l.getServer().isSameThread()) throw new IllegalStateException("server thread required");
        if(radius<1 || radius>15) throw new IllegalArgumentException("radius");
        var index=levels.get(l);
        if(index==null) return;
        int x=origin.getX(),y=origin.getY(),z=origin.getZ();
        // Entities can move between the living tick and this scan. Charge the current
        // sample only, even when several old buckets have converged on one point.
        var quotas=new HashMap<BlockPos,Integer>();
        for(int i=(x-radius)>>2;i<=(x+radius)>>2;i++)
            for(int j=(y-radius)>>2;j<=(y+radius)>>2;j++)
                for(int k=(z-radius)>>2;k<=(z+radius)>>2;k++) {
                    var cells=index.groups.get(BlockPos.asLong(i,j,k));
                    if(cells==null) continue;
                    for(var entry:cells.entrySet()) {
                        var cell=entry.getKey();
                        int dx=(cell.getX()>>2)-x,dy=(cell.getY()>>2)-y,dz=(cell.getZ()>>2)-z;
                        if(Math.abs(dx)>radius || Math.abs(dy)>radius || Math.abs(dz)>radius) continue;
                        int distance=squareGap(dx)+squareGap(dy)+squareGap(dz);
                        if(distance>radius*radius || distance>25 && ((dx+5*dy+7*dz-phase)&15)!=0) continue;
                        // Changes since the last refresh never authorize a stale sighting.
                        int checks=PER_POINT*2;
                        for(var e:entry.getValue()) {
                            if(checks--==0) break;
                            if(!e.isAddedToWorld() || e.level()!=l || !e.isAlive() || e.isSpectator() || e.isInvisible()
                                    || e instanceof ItemEntity item && item.getItem().isEmpty()) continue;
                            var point=anchor(e);
                            if(!e.getBoundingBox().contains(net.minecraft.world.phys.Vec3.atCenterOf(point).scale(.25))) continue;
                            if(!point.equals(cell)) {
                                int a=(point.getX()>>2)-x,b=(point.getY()>>2)-y,c=(point.getZ()>>2)-z;
                                if(Math.abs(a)>radius || Math.abs(b)>radius || Math.abs(c)>radius) continue;
                                int d=squareGap(a)+squareGap(b)+squareGap(c);
                                if(d>radius*radius || d>25 && ((a+5*b+7*c-phase)&15)!=0) continue;
                            }
                            int used=quotas.getOrDefault(point,0);
                            if(used>=PER_POINT) continue;
                            quotas.put(point,used+1);
                            accept.accept(e);
                        }
                    }
                }
    }

    private static int squareGap(int offset) {
        int gap=Math.max(0,Math.abs(offset)-1);
        return gap*gap;
    }
}
