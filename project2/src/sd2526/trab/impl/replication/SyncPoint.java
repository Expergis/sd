package sd2526.trab.impl.replication;

import java.util.concurrent.ConcurrentHashMap;

public class SyncPoint {
    private final ConcurrentHashMap<Long, String> result;
    private long version;

    private SyncPoint() {
        this.result = new ConcurrentHashMap<>();
        this.version = -1;
    }

    private static SyncPoint instance = null;

    public static synchronized SyncPoint getSyncPoint() {
        if (SyncPoint.instance == null)
            SyncPoint.instance = new SyncPoint();

        return SyncPoint.instance;
    }

    public synchronized String waitForResult(long n) {
        while (version < n) {
            try {
                wait();
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return null;
            }
        }

        return result.remove(n);
    }

    public synchronized void waitForVersion(long n) {
        while (version < n) {
            try {
                wait();
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return;
            }
        }
    }

    public synchronized void setResult(long n, String res) {
        if (n <= version)
            return;

        if (res != null)
            result.put(n, res);

        version = n;
        notifyAll();
    }

    public synchronized long version() {
        return version;
    }
}