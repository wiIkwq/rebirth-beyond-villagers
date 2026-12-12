import java.lang.management.ManagementFactory;
import javax.management.ObjectName;
import java.util.Arrays;

/** Read the local dedicated server's published tick ring. No remote JMX connector. */
public final class Sample {
    public static void premain(String options) {
        Thread sampler = new Thread(() -> {
            try {
                var beans = ManagementFactory.getPlatformMBeanServer();
                var name = new ObjectName("net.minecraft.server:type=Server");
                while (!beans.isRegistered(name)) Thread.sleep(500);
                Thread.sleep(10000);
                var os = (com.sun.management.OperatingSystemMXBean) ManagementFactory.getOperatingSystemMXBean();
                long cpu = os.getProcessCpuTime();
                long start = System.nanoTime();
                long before = collections();
                Thread.sleep(5500);
                long[] ticks = ((long[]) beans.getAttribute(name, "tickTimes")).clone();
                System.out.printf(java.util.Locale.ROOT, "BASELINE %.4f %d %d %s%n",
                        (os.getProcessCpuTime()-cpu)/(double)(System.nanoTime()-start),
                        ManagementFactory.getMemoryMXBean().getHeapMemoryUsage().getUsed(),
                        collections()-before, Arrays.toString(ticks));
            } catch (Exception e) { e.printStackTrace(); }
        }, "rebirth-benchmark");
        sampler.setDaemon(true);
        sampler.start();
    }

    static long collections() {
        return ManagementFactory.getGarbageCollectorMXBeans().stream()
                .mapToLong(java.lang.management.GarbageCollectorMXBean::getCollectionCount).sum();
    }
}
