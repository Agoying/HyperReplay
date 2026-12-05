package com.hyperreplay.core;

import android.content.Context;
import android.util.Log;

import java.io.BufferedOutputStream;
import java.io.DataOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.RandomAccessFile;
import java.nio.ByteBuffer;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

/**
 * Encoded-sample ring buffer with two tiers:
 *  1. a bounded pool of reused byte[] blocks (no per-frame allocation churn), and
 *  2. optional segmented disk spool for windows too long to hold in RAM.
 *
 * Only encoded access units are stored - never raw frames. Saving takes a cheap
 * snapshot (list copy + pin) and muxes on a background thread.
 */
public final class ReplayBuffer {
    private static final String TAG = "HR.Buffer";
    private static final int TRACK_VIDEO = 0;
    private static final int TRACK_AUDIO = 1;
    private static final long SEGMENT_LIMIT = 8L * 1024 * 1024;
    private static final long MAX_POOL_BYTES = 40L * 1024 * 1024;

    public static final class Entry {
        public final int track;
        public final long ptsUs;
        public final int flags;
        public final int length;
        byte[] mem;
        Segment seg;
        long offset;
        int pins;

        Entry(int track, long ptsUs, int flags, int length) {
            this.track = track;
            this.ptsUs = ptsUs;
            this.flags = flags;
            this.length = length;
        }

        public boolean isVideo() {
            return track == TRACK_VIDEO;
        }

        public boolean isKeyFrame() {
            return track == TRACK_VIDEO && (flags & 1) != 0;
        }
    }

    static final class Segment {
        final long id;
        final File file;
        long size;
        int live;
        int refs;
        boolean closed;
        DataOutputStream out;

        Segment(long id, File file) {
            this.id = id;
            this.file = file;
        }
    }

    public static final class Stats {
        public final long durationUs;
        public final long totalBytes;
        public final long memoryBytes;
        public final int samples;
        public final int keyFrames;
        public final int segments;
        public final boolean disk;

        Stats(long durationUs, long totalBytes, long memoryBytes, int samples,
              int keyFrames, int segments, boolean disk) {
            this.durationUs = durationUs;
            this.totalBytes = totalBytes;
            this.memoryBytes = memoryBytes;
            this.samples = samples;
            this.keyFrames = keyFrames;
            this.segments = segments;
            this.disk = disk;
        }
    }

    public final class Snapshot {
        public final List<Entry> entries;
        public final long startUs;
        public final long endUs;
        private boolean closed;

        Snapshot(List<Entry> entries, long startUs, long endUs) {
            this.entries = entries;
            this.startUs = startUs;
            this.endUs = endUs;
        }

        public long durationUs() {
            return Math.max(0, endUs - startUs);
        }

        public byte[] data(Entry e) {
            if (e.mem != null) return e.mem;
            if (e.seg == null) return null;
            RandomAccessFile raf = null;
            try {
                raf = new RandomAccessFile(e.seg.file, "r");
                raf.seek(e.offset);
                byte[] out = new byte[e.length];
                raf.readFully(out);
                return out;
            } catch (IOException ex) {
                Log.w(TAG, "read disk sample failed", ex);
                return null;
            } finally {
                closeQuietly(raf);
            }
        }

        public void close() {
            if (closed) return;
            closed = true;
            synchronized (ReplayBuffer.this) {
                for (Entry e : entries) {
                    if (e.pins > 0) e.pins--;
                    if (e.seg != null) {
                        e.seg.refs = Math.max(0, e.seg.refs - 1);
                        cleanup(e.seg);
                    }
                }
            }
        }
    }

    private final ArrayDeque<Entry> entries = new ArrayDeque<>();
    private final ArrayDeque<byte[]>[] pool;
    private final long maxDurationUs;
    private final long maxTotalBytes;
    private final long maxMemoryBytes;
    private final boolean diskEnabled;
    private final File diskDir;
    private final long startedAtUs = System.nanoTime() / 1000L;

    private long totalBytes;
    private long memoryBytes;
    private long pooledBytes;
    private int keyFrames;
    private Segment current;
    private long nextSegmentId = 1;
    private int segmentCount;
    private boolean diskFailed;
    private int generation;

    @SuppressWarnings("unchecked")
    public ReplayBuffer(Context context, CaptureConfig cfg, boolean diskEnabled, File diskDir) {
        this.maxDurationUs = cfg.durationSec * 1_000_000L;
        this.maxTotalBytes = Math.max(16L * 1024 * 1024, cfg.cacheBytes + cfg.cacheBytes / 5);
        this.maxMemoryBytes = (long) Math.max(24, cfg.memoryBudgetMb) * 1024 * 1024;
        this.diskEnabled = diskEnabled && diskDir != null;
        this.diskDir = diskDir;
        this.pool = new ArrayDeque[24];
        if (this.diskEnabled) {
            //noinspection ResultOfMethodCallIgnored
            diskDir.mkdirs();
            cleanStaleFiles();
        }
    }

    public synchronized int generation() {
        return generation;
    }

    public synchronized void add(int track, long ptsUs, int flags, ByteBuffer src) {
        int len = src.remaining();
        if (len <= 0) return;
        byte[] block = obtain(len);
        src.get(block, 0, len);
        Entry e = new Entry(track, ptsUs, flags, len);
        e.mem = block;
        memoryBytes += len;

        if (diskEnabled && !diskFailed) {
            try {
                Segment seg = currentSegment();
                e.seg = seg;
                e.offset = seg.size;
                writeRecord(seg, e, block);
                seg.live++;
            } catch (IOException ex) {
                diskFailed = true;
                e.seg = null;
                Log.w(TAG, "disk tier disabled after IO error", ex);
            }
        }

        entries.addLast(e);
        totalBytes += len;
        if (track == TRACK_VIDEO && (flags & 1) != 0) keyFrames++;

        evict();
        trimMemory();
        generation++;
    }

    private void writeRecord(Segment seg, Entry e, byte[] data) throws IOException {
        if (seg.out == null) {
            seg.out = new DataOutputStream(new BufferedOutputStream(
                    new FileOutputStream(seg.file, true), 64 * 1024));
        }
        seg.out.writeByte(e.track);
        seg.out.writeInt(e.flags);
        seg.out.writeLong(e.ptsUs);
        seg.out.writeInt(e.length);
        seg.out.write(data, 0, e.length);
        seg.size += 17L + e.length;
    }

    private Segment currentSegment() throws IOException {
        if (current == null) {
            current = new Segment(nextSegmentId++, new File(diskDir, "seg-" + System.currentTimeMillis()
                    + "-" + (nextSegmentId) + ".hrs"));
            if (!current.file.createNewFile() && !current.file.exists()) {
                throw new IOException("cannot create segment");
            }
            segmentCount++;
        } else if (current.size >= SEGMENT_LIMIT) {
            current.out.flush();
            current.out.close();
            current.out = null;
            current.closed = true;
            cleanup(current);
            current = new Segment(nextSegmentId++, new File(diskDir, "seg-" + System.currentTimeMillis()
                    + "-" + (nextSegmentId) + ".hrs"));
            if (!current.file.createNewFile() && !current.file.exists()) {
                throw new IOException("cannot create segment");
            }
            segmentCount++;
        }
        return current;
    }

    private void evict() {
        long newest = entries.isEmpty() ? 0 : entries.peekLast().ptsUs;
        while (!entries.isEmpty()) {
            Entry first = entries.peekFirst();
            boolean tooOld = newest - first.ptsUs > maxDurationUs;
            boolean tooBig = totalBytes > maxTotalBytes;
            if (!tooOld && !tooBig) break;
            entries.removeFirst();
            totalBytes -= first.length;
            if (first.mem != null) {
                memoryBytes -= first.length;
                if (first.pins == 0) recycle(first.mem);
                first.mem = null;
            }
            if (first.isKeyFrame() && keyFrames > 0) keyFrames--;
            if (first.seg != null) {
                first.seg.live = Math.max(0, first.seg.live - 1);
                cleanup(first.seg);
            }
        }
    }

    /** Once encoded bytes are safely on disk, drop the RAM copy to keep the tier bounded. */
    private void trimMemory() {
        if (!diskEnabled || diskFailed) return;
        if (memoryBytes <= maxMemoryBytes) return;
        Iterator<Entry> it = entries.iterator();
        while (it.hasNext() && memoryBytes > maxMemoryBytes) {
            Entry e = it.next();
            if (e.mem != null && e.seg != null && e.pins == 0) {
                memoryBytes -= e.length;
                recycle(e.mem);
                e.mem = null;
            }
        }
    }

    public synchronized Snapshot snapshot(long durationUs) {
        if (entries.isEmpty()) return new Snapshot(new ArrayList<Entry>(), 0, 0);
        long end = entries.peekLast().ptsUs;
        for (Entry e : entries) {
            if (e.ptsUs > end) end = e.ptsUs;
        }
        long cutoff = end - Math.min(durationUs, maxDurationUs);
        if (current != null && current.out != null) {
            try {
                current.out.flush();
            } catch (IOException ex) {
                diskFailed = true;
            }
        }

        // Prefer the newest keyframe at or before the cutoff: decodable and >= requested length.
        Entry startEntry = null;
        for (Entry e : entries) {
            if (e.isKeyFrame() && e.ptsUs <= cutoff + 1) {
                startEntry = e;
            } else if (e.ptsUs > cutoff && startEntry != null) {
                break;
            }
        }
        long start = startEntry == null ? 0 : startEntry.ptsUs;
        if (startEntry == null) {
            for (Entry e : entries) {
                if (e.isVideo() && e.isKeyFrame()) {
                    start = e.ptsUs;
                    startEntry = e;
                    break;
                }
            }
        }
        if (startEntry == null) start = entries.peekFirst().ptsUs;

        List<Entry> list = new ArrayList<>();
        boolean videoStarted = false;
        for (Entry e : entries) {
            if (e.ptsUs < start - 60_000L) continue;
            if (e.isVideo()) {
                if (e.ptsUs < start) continue;
                videoStarted = true;
            } else if (!videoStarted) {
                continue;
            }
            e.pins++;
            if (e.seg != null) {
                e.seg.refs++;
            }
            list.add(e);
        }
        return new Snapshot(list, start, end);
    }

    public synchronized Stats stats() {
        long first = entries.isEmpty() ? 0 : entries.peekFirst().ptsUs;
        long last = entries.isEmpty() ? 0 : entries.peekLast().ptsUs;
        int segs = 0;
        if (diskEnabled) {
            File[] files = diskDir.listFiles();
            if (files != null) segs = files.length;
        }
        return new Stats(Math.max(0, last - first), totalBytes, memoryBytes,
                entries.size(), keyFrames, segs, diskEnabled && !diskFailed);
    }

    public synchronized long cacheStartUs() {
        return entries.isEmpty() ? System.nanoTime() / 1000L : entries.peekFirst().ptsUs;
    }

    public synchronized void clear() {
        generation++;
        Snapshot s = snapshot(0);
        // Snapshot pins; drop ring references then release.
        entries.clear();
        totalBytes = 0;
        memoryBytes = 0;
        keyFrames = 0;
        segmentCount = 0;
        current = null;
        s.close();
        // Everything is unreferenced now; delete all spool files.
        if (diskEnabled) {
            File[] files = diskDir.listFiles();
            if (files != null) {
                for (File f : files) {
                    //noinspection ResultOfMethodCallIgnored
                    f.delete();
                }
            }
        }
    }

    public synchronized void close() {
        generation++;
        entries.clear();
        totalBytes = 0;
        memoryBytes = 0;
        keyFrames = 0;
        if (current != null) {
            try {
                if (current.out != null) current.out.close();
            } catch (IOException ignored) {
            }
            current = null;
        }
        for (ArrayDeque<byte[]> bucket : pool) {
            if (bucket != null) bucket.clear();
        }
        pooledBytes = 0;
        if (diskEnabled) {
            File[] files = diskDir.listFiles();
            if (files != null) {
                for (File f : files) {
                    //noinspection ResultOfMethodCallIgnored
                    f.delete();
                }
            }
        }
    }

    private void cleanup(Segment seg) {
        if (seg == null || seg == current) return;
        if (seg.live <= 0 && seg.refs <= 0 && seg.file.exists()) {
            if (seg.out != null) {
                try {
                    seg.out.close();
                } catch (IOException ignored) {
                }
                seg.out = null;
            }
            //noinspection ResultOfMethodCallIgnored
            seg.file.delete();
        }
    }

    private void cleanStaleFiles() {
        File[] files = diskDir.listFiles();
        if (files == null) return;
        for (File f : files) {
            if (f.getName().startsWith("seg-") && f.getName().endsWith(".hrs")) {
                //noinspection ResultOfMethodCallIgnored
                f.delete();
            }
        }
    }

    private int countSegments() {
        File[] files = diskDir.listFiles();
        return files == null ? 0 : files.length;
    }

    private byte[] obtain(int n) {
        int cap = 32;
        while (cap < n) cap <<= 1;
        int idx = 31 - Integer.numberOfLeadingZeros(cap);
        if (idx >= pool.length) return new byte[n];
        ArrayDeque<byte[]> bucket = pool[idx];
        if (bucket == null) {
            bucket = new ArrayDeque<>();
            pool[idx] = bucket;
        }
        byte[] b = bucket.pollFirst();
        if (b == null) return new byte[cap];
        pooledBytes -= b.length;
        return b;
    }

    private void recycle(byte[] b) {
        if (b == null || b.length > 4 * 1024 * 1024) return;
        int idx = 31 - Integer.numberOfLeadingZeros(b.length);
        if (idx < 0 || idx >= pool.length) return;
        if (pooledBytes + b.length > MAX_POOL_BYTES) return;
        ArrayDeque<byte[]> bucket = pool[idx];
        if (bucket == null) {
            bucket = new ArrayDeque<>();
            pool[idx] = bucket;
        }
        if (bucket.size() < 96) {
            bucket.addLast(b);
            pooledBytes += b.length;
        }
    }

    private static void closeQuietly(RandomAccessFile f) {
        if (f != null) {
            try {
                f.close();
            } catch (IOException ignored) {
            }
        }
    }
}
