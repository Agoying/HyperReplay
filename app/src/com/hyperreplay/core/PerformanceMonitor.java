package com.hyperreplay.core;

import android.app.ActivityManager;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.os.BatteryManager;
import android.os.Debug;
import android.os.PowerManager;
import android.os.Process;

import java.io.BufferedReader;
import java.io.FileReader;

/** Lightweight /proc + battery sampler used by the notification and the thermal governor. */
public final class PerformanceMonitor {
    public static final class Sample {
        public final float cpuPercent;
        public final int pssMb;
        public final float batteryTempC;
        public final int thermalStatus;
        public final boolean charging;

        Sample(float cpuPercent, int pssMb, float batteryTempC, int thermalStatus, boolean charging) {
            this.cpuPercent = cpuPercent;
            this.pssMb = pssMb;
            this.batteryTempC = batteryTempC;
            this.thermalStatus = thermalStatus;
            this.charging = charging;
        }
    }

    private final Context context;
    private long lastProcTicks;
    private long lastTotalTicks;
    private long lastWallMs;

    public PerformanceMonitor(Context context) {
        this.context = context.getApplicationContext();
    }

    public Sample sample() {
        long[] total = readTotal();
        long[] proc = readProcess();
        long now = System.currentTimeMillis();
        float cpu = 0;
        if (total != null && proc != null && lastTotalTicks > 0 && lastProcTicks > 0) {
            long dt = total[0] - lastTotalTicks;
            long dp = proc[0] - lastProcTicks;
            if (dt > 0) {
                int cores = Runtime.getRuntime().availableProcessors();
                cpu = Math.max(0, Math.min(100f, 100f * dp * cores / dt));
            }
        }
        if (total != null) lastTotalTicks = total[0];
        if (proc != null) lastProcTicks = proc[0];
        lastWallMs = now;

        int pss = 0;
        try {
            ActivityManager am = (ActivityManager) context.getSystemService(Context.ACTIVITY_SERVICE);
            Debug.MemoryInfo[] infos = am.getProcessMemoryInfo(new int[]{Process.myPid()});
            if (infos != null && infos.length > 0) pss = infos[0].getTotalPss() / 1024;
        } catch (Throwable ignored) {
        }

        float temp = 0;
        boolean charging = false;
        try {
            Intent b = context.registerReceiver(null, new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
            if (b != null) {
                int t = b.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0);
                temp = t / 10f;
                int status = b.getIntExtra(BatteryManager.EXTRA_STATUS, -1);
                charging = status == BatteryManager.BATTERY_STATUS_CHARGING
                        || status == BatteryManager.BATTERY_STATUS_FULL;
            }
        } catch (Throwable ignored) {
        }

        int thermal = 0;
        try {
            PowerManager pm = (PowerManager) context.getSystemService(Context.POWER_SERVICE);
            thermal = pm.getCurrentThermalStatus();
        } catch (Throwable ignored) {
        }
        return new Sample(cpu, pss, temp, thermal, charging);
    }

    private static long[] readTotal() {
        try (BufferedReader r = new BufferedReader(new FileReader("/proc/stat"))) {
            String line = r.readLine();
            if (line == null) return null;
            String[] p = line.trim().split("\\s+");
            long total = 0;
            for (int i = 1; i < p.length; i++) {
                try {
                    total += Long.parseLong(p[i]);
                } catch (NumberFormatException ignored) {
                }
            }
            return new long[]{total};
        } catch (Throwable t) {
            return null;
        }
    }

    private static long[] readProcess() {
        try (BufferedReader r = new BufferedReader(new FileReader("/proc/self/stat"))) {
            String line = r.readLine();
            if (line == null) return null;
            int end = line.lastIndexOf(')');
            if (end < 0 || end + 2 >= line.length()) return null;
            String[] p = line.substring(end + 2).trim().split("\\s+");
            // after comm: state=0, ppid=1, ... utime=11, stime=12
            if (p.length < 13) return null;
            long utime = Long.parseLong(p[11]);
            long stime = Long.parseLong(p[12]);
            return new long[]{utime + stime};
        } catch (Throwable t) {
            return null;
        }
    }
}
