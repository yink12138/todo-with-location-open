package cn.nearby.todo.demo;

import java.util.concurrent.*;

/** One writer for task, location, search and notification actions. */
final class AppJobs {
    static final ExecutorService IO=Executors.newSingleThreadExecutor(r->{Thread t=new Thread(r,"nearby-state");t.setDaemon(true);return t;});
    static void run(Runnable task){IO.execute(task);}
}
