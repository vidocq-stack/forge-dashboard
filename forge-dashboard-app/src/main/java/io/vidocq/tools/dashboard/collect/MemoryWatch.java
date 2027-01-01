package io.vidocq.tools.dashboard.collect;

import io.vidocq.tools.dashboard.live.ChangeBus;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.event.Observes;
import jakarta.enterprise.event.Shutdown;
import jakarta.enterprise.event.Startup;
import jakarta.inject.Inject;
import org.eclipse.microprofile.config.inject.ConfigProperty;

import java.lang.management.BufferPoolMXBean;
import java.lang.management.ClassLoadingMXBean;
import java.lang.management.GarbageCollectorMXBean;
import java.lang.management.ManagementFactory;
import java.lang.management.MemoryMXBean;
import java.lang.management.MemoryPoolMXBean;
import java.lang.management.MemoryType;
import java.lang.management.MemoryUsage;
import java.lang.management.ThreadMXBean;
import java.util.Locale;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

/**
 * Writes one line of the JVM's memory to the log every {@code dashboard.collect.memory.seconds} (10 min): the heap, what
 * the heap kept after its last collection, the memory outside the heap, the direct buffers, the threads, the open
 * pages (the UIs subscribed to the change bus) and the collector's work. The container is limited to 1 GB and the
 * heap to 70 % of it, so a container that grows is told apart by these lines: the figure that keeps rising is the
 * one that leaks. {@code dashboard.collect.memory.seconds=0} turns it off.
 */
@ApplicationScoped
public class MemoryWatch {

    private static final System.Logger LOG = System.getLogger(MemoryWatch.class.getName());
    private static final long MB = 1024L * 1024L;

    /**
     * One reading; a figure the JVM does not give is negative.
     *
     * @param keptAfterGc what the heap's pools held after their last collection: the live data, garbage excluded
     */
    public record Reading(long heapUsed, long keptAfterGc, long heapMax, long nonHeap, long directBuffers, int threads,
                          long classes, int openPages, long gcCount, long gcMillis, long cpuMillis) {
    }

    private final ChangeBus bus;
    private ScheduledExecutorService executor;

    @Inject
    @ConfigProperty(name = "dashboard.collect.memory.seconds", defaultValue = "600")
    long seconds;

    @Inject
    public MemoryWatch(ChangeBus bus) {
        this.bus = bus;
    }

    public void onStart(@Observes Startup event) {
        if (seconds <= 0) {
            return;
        }
        executor = Executors.newSingleThreadScheduledExecutor(Thread.ofVirtual().name("memory-watch").factory());
        executor.scheduleWithFixedDelay(this::log, 60, seconds, TimeUnit.SECONDS);
    }

    public void onStop(@Observes Shutdown event) {
        if (executor != null) {
            executor.shutdownNow();
        }
    }

    private void log() {
        try {
            LOG.log(System.Logger.Level.INFO, format(read()));
        } catch (RuntimeException e) {
            LOG.log(System.Logger.Level.WARNING, "Memory reading failed", e);
        }
    }

    Reading read() {
        MemoryMXBean memory = ManagementFactory.getMemoryMXBean();
        MemoryUsage heap = memory.getHeapMemoryUsage();
        long kept = -1;
        for (MemoryPoolMXBean pool : ManagementFactory.getMemoryPoolMXBeans()) {
            MemoryUsage after = pool.getType() == MemoryType.HEAP ? pool.getCollectionUsage() : null;
            if (after != null) {
                kept = Math.max(kept, 0) + after.getUsed();
            }
        }
        long direct = ManagementFactory.getPlatformMXBeans(BufferPoolMXBean.class).stream()
                .filter(pool -> "direct".equals(pool.getName())).mapToLong(BufferPoolMXBean::getMemoryUsed).sum();
        ThreadMXBean threads = ManagementFactory.getThreadMXBean();
        ClassLoadingMXBean classes = ManagementFactory.getClassLoadingMXBean();
        long gcCount = 0;
        long gcMillis = 0;
        for (GarbageCollectorMXBean gc : ManagementFactory.getGarbageCollectorMXBeans()) {
            gcCount += Math.max(gc.getCollectionCount(), 0);
            gcMillis += Math.max(gc.getCollectionTime(), 0);
        }
        long cpu = ManagementFactory.getOperatingSystemMXBean() instanceof com.sun.management.OperatingSystemMXBean os
                ? os.getProcessCpuTime() / 1_000_000 : -1;
        return new Reading(heap.getUsed(), kept, heap.getMax(), memory.getNonHeapMemoryUsage().getUsed(), direct,
                threads.getThreadCount(), classes.getLoadedClassCount(), bus.listenerCount(), gcCount, gcMillis, cpu);
    }

    static String format(Reading r) {
        return String.format(Locale.ROOT,
                "Memory: heap %s (%s max), kept after GC %s, non-heap %s, direct buffers %s, threads %d, classes %d, "
                        + "open pages %d, GC %d (%d ms), collected %d ms of CPU",
                mb(r.heapUsed()), mb(r.heapMax()), mb(r.keptAfterGc()), mb(r.nonHeap()), mb(r.directBuffers()),
                r.threads(), r.classes(), r.openPages(), r.gcCount(), r.gcMillis(), r.cpuMillis());
    }

    private static String mb(long bytes) {
        return bytes < 0 ? "n/a" : bytes / MB + " MB";
    }
}
