package dev.rebirth.beyondvillagers;

import dev.rebirth.beyondvillagers.perception.Directions;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.*;
import net.minecraft.world.level.levelgen.Heightmap;

/** Only the stand chooses and preloads scenes. Sensor queries run on loaded chunks. */
final class TerrainTrial {
    private static final Map<String,BlockPos> scenes=new LinkedHashMap<>();
    private static BlockPos village,forest;
    static void tick(ServerLevel l,int t) {
        if(t==2) {
            village=Objects.requireNonNull(l.findNearestMapStructure(StructureTags.VILLAGE,BlockPos.ZERO,10,false));
            var biome=l.findClosestBiome3d(b->b.is(BiomeTags.IS_FOREST),new BlockPos(0,80,0),1800,32,64);
            forest=Objects.requireNonNull(biome).getFirst();
            for(var p:List.of(village,forest)) for(int x=-1;x<=1;x++) for(int z=-1;z<=1;z++)
                l.setChunkForced((p.getX()>>4)+x,(p.getZ()>>4)+z,true);
            l.setDayTime(1000);
        }
        if(t==60) {
            for(var entry:Map.of("village",village,"forest",forest).entrySet()) {
                var center=entry.getValue();
                for(int i=0;i<256;i++) {
                    var p=l.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,center.offset(i%16-8,0,i/16-8));
                    if(l.isEmptyBlock(p) && l.isEmptyBlock(p.above()) &&
                            (!entry.getKey().equals("forest") || l.getBiome(p).is(BiomeTags.IS_FOREST))) {
                        scenes.put(entry.getKey(),p); break;
                    }
                }
            }
            for(int x=-10;x<=10 && !scenes.containsKey("cave");x++)
                for(int y=-42;y<52;y++) {
                    var p=new BlockPos(village.getX()+x,y,village.getZ());
                    if(l.isEmptyBlock(p) && l.isEmptyBlock(p.above()) && !l.canSeeSky(p) &&
                            l.getBlockState(p.below()).isSolidRender(l,p.below())) {
                        scenes.put("cave",p); break;
                    }
                }
            Lab.require(scenes.size()==3,"missing fixture "+scenes);
        }
        if(t==85) l.setDayTime(18000);
        if(t==65 || t==100 || t==120) {
            for(var e:scenes.entrySet()) {
                var p=e.getValue();
                var actor=ProbeMob.type.create(l);
                actor.moveTo(p.getX()+.5,p.getY(),p.getZ()+.5,0,0);
                if(t==120) PerceptionTests.geometryOnly(actor);
                for(int radius:new int[]{5,10,15}) {
                    var scan=VoxelSensor.scan(actor,actor.identity(),Directions.sphere(256,0),radius,8192);
                    Lab.require(!scan.truncated(),"unexpected truncation");
                    System.out.printf("TERRAIN,%s,%s,%d,%d,%d,%d,%d,%d,%d,%d%n",e.getKey(),
                            t==65?"day":t==100?"night":"night_vision",p.getX(),p.getY(),p.getZ(),
                            radius,l.getMaxLocalRawBrightness(p.above()),scan.visits(),scan.view().samples().size(),
                            scan.view().sightings().size());
                }
            }
            if(t==120) Lab.finish(l,"terrain");
        }
    }
}
