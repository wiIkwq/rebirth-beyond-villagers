package dev.rebirth.beyondvillagers;

import dev.rebirth.beyondvillagers.awake.Motor;
import java.util.ArrayList;
import net.minecraft.core.BlockPos;
import net.minecraft.network.protocol.game.ClientboundMoveEntityPacket;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.level.entity.EntityTypeTest;
import net.minecraft.world.phys.*;

/** Server-only actuator. The caller receives displacement or a refusal, never a collision map. */
final class MotorControl {
    private final Villager body;
    private final BodyAction.Area area;
    private final double startY;
    private final BlockPos destination;
    private double distance;
    MotorControl(Villager body,BodyAction.Area area,BlockPos destination) {
        this.destination=destination;
        this.body=body;
        this.area=area;
        startY=body.getY();
    }
    double distance() { return distance; }

    private boolean support(int x,int z,double y) {
        var level=area.level();
        var p=BlockPos.containing(x,y-.001,z);
        var base=level.getBlockState(p);
        double surface=p.getY()+(BodyAction.bottomSlab(base)?.5:
                base.isCollisionShapeFullBlock(level,p)?1:0);
        return surface>p.getY() && Math.abs(surface-y)<.001 && area.contains(BlockPos.containing(x,y,z))
                && level.getFluidState(p.above()).isEmpty() && level.getFluidState(p.above(2)).isEmpty();
    }
    // One tick's swept AABB also covers Minecraft's axis-separated collision resolution.
    // Only a planned half-step may have different support planes under the two feet.
    private boolean safe(Vec3 delta,double endY) {
        var level=area.level();
        var box=body.getBoundingBox();
        var swept=box.expandTowards(delta);
        if(Math.abs(endY-startY)>.501 || box.getXsize()>1 || box.getZsize()>1 || box.getYsize()>2
                || !level.getWorldBorder().isWithinBounds(BlockPos.containing(swept.minX,endY,swept.minZ))
                || !level.getWorldBorder().isWithinBounds(BlockPos.containing(swept.maxX,endY,swept.maxZ))) return false;
        for(int x=Mth.floor(swept.minX);x<=Mth.floor(swept.maxX-1e-7);x++)
            for(int z=Mth.floor(swept.minZ);z<=Mth.floor(swept.maxZ-1e-7);z++) {
                if(!level.hasChunkAt(BlockPos.containing(x,endY,z))) return false;
                boolean entering=x==destination.getX() && z==destination.getZ();
                if(!support(x,z,endY) && (entering || !support(x,z,startY))) return false;
            }
        var upper=swept.move(0,Math.max(startY,endY)-box.minY,0);
        if(!level.noCollision(body,upper)) return false;
        var others=new ArrayList<LivingEntity>(1);
        level.getEntities(EntityTypeTest.forClass(LivingEntity.class),swept.minmax(upper),
                e->e!=body && e.isAlive() && !e.isSpectator(),others,1);
        return others.isEmpty();
    }

    boolean atRest(double endY) { return safe(Vec3.ZERO,endY); }

    boolean settle(double endY) {
        if(!safe(Vec3.ZERO,endY)) return false;
        body.move(MoverType.SELF,new Vec3(0,-.08,0));
        return true;
    }

    Vec3 drive(Motor.Control control,double remaining,double endY) {
        double speed=Math.min(remaining,control.speed(body.getAttributeValue(Attributes.MOVEMENT_SPEED)));
        var delta=new Vec3(control.x()*speed,0,control.z()*speed);
        if(!safe(delta,endY)) return null;
        var before=body.position();
        body.move(MoverType.SELF,delta.add(0,-.08,0));
        var actual=body.position().subtract(before);
        distance+=actual.horizontalDistance();
        if(actual.horizontalDistanceSqr()>1e-8) align(actual);
        return actual;
    }

    static long broadcasts,payloadBytes;
    private void align(Vec3 actual) {
        float yaw=(float)Math.toDegrees(Math.atan2(-actual.x,actual.z));
        body.setYRot(yaw);
        body.setYBodyRot(yaw);
        body.setYHeadRot(yaw);
        body.setXRot(0);
        // A late tracker may miss the first part of the leg. Keep the same vanilla
        // rotation target while actually moving, at most once per tick (at most 96 per leg).
        // Vanilla tracking remains solely responsible for positional deltas.
        broadcasts++;
        payloadBytes+=9+net.minecraft.network.FriendlyByteBuf.getVarIntSize(body.getId());
        area.level().getChunkSource().broadcast(body,new ClientboundMoveEntityPacket.PosRot(
                body.getId(),(short)0,(short)0,(short)0,(byte)Mth.floor(yaw*256f/360f),(byte)0,body.onGround()));
    }
}
