package nova.visuals;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

/** Background threads of the mod. They end after a while without work. */
final class Workers {
    /** One thread each, so that jobs of one owner never overlap. */
    static final ExecutorService ART=pool("Nova menu artwork",1), PAGES=pool("Nova menu pages",1), FILES=pool("Nova settings",1),
            NET=pool("Nova updates",1), MEDIA=pool("Nova media",1);
    /** They mostly wait for the helpers of GlHands. */
    static final ExecutorService MAKERS=pool("Nova programs",GlHands.COUNT);
    /** Reads and writes the code of a pack ahead. */
    static final ExecutorService CODE=pool("Nova shader code",4);
    /** Leaves cores for the render thread, the server and the game's own chunk builders. */
    static final int COUNT=Math.clamp(Runtime.getRuntime().availableProcessors()/2-1,1,6);
    static final ExecutorService POOL=pool("Nova worker",COUNT);

    private Workers() {}

    private static ExecutorService pool(String name,int threads) {
        var number=new AtomicInteger();
        var pool=new ThreadPoolExecutor(threads,threads,20,TimeUnit.SECONDS,new LinkedBlockingQueue<>(),task->
                Thread.ofPlatform().name(threads==1?name:name+" "+number.incrementAndGet())
                        .daemon(true).priority(Thread.NORM_PRIORITY-1).unstarted(task));
        pool.allowCoreThreadTimeOut(true);
        return pool;
    }
}
