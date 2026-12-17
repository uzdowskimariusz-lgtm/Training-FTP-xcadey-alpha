package com.xcadey.template;

import java.io.*;
import java.util.*;

final class FitWorkout {
    static final class Step {
        String name; long ms; long low, high; boolean open;
        String target() {
            if (low > 1000 && high > 1000) return (low - 1000) + "-" + (high - 1000) + "W";
            if (low > 0 && high > 0 && high <= 1000) return low + "-" + high + "%FTP";
            return "bez celu";
        }
    }

    static List<Step> read(File file) throws IOException {
        byte[] d = new byte[(int) file.length()];
        try (DataInputStream in = new DataInputStream(new FileInputStream(file))) { in.readFully(d); }
        int i = d[0] & 255;
        int end = i + (int) num(d, 4, 4, false);
        int[][][] fields = new int[16][][];
        int[] global = new int[16], extra = new int[16];
        boolean[] big = new boolean[16];
        List<Step> out = new ArrayList<>();
        List<Integer> starts = new ArrayList<>();
        while (i < end) {
            int h = d[i++] & 255;
            boolean compressed = (h & 128) != 0;
            int local = compressed ? (h >> 5) & 3 : h & 15;
            if (!compressed && (h & 64) != 0) {
                big[local] = d[i + 1] != 0;
                global[local] = (int) num(d, i + 2, 2, big[local]);
                int n = d[i + 4] & 255;
                i += 5;
                fields[local] = new int[n][];
                for (int k = 0; k < n; k++, i += 3)
                    fields[local][k] = new int[] { d[i] & 255, d[i + 1] & 255, d[i + 2] & 31 };
                extra[local] = 0;
                if ((h & 32) != 0) {
                    int m = d[i++] & 255;
                    for (int k = 0; k < m; k++, i += 3) extra[local] += d[i + 1] & 255;
                }
                continue;
            }
            Map<Integer, Long> v = new HashMap<>();
            String name = "";
            for (int[] f : fields[local]) {
                if (f[2] == 7) {
                    if (f[0] == 0) name = new String(d, i, f[1], "UTF-8").split("\0", 2)[0];
                } else if (f[1] <= 4) v.put(f[0], num(d, i, f[1], big[local]));
                i += f[1];
            }
            i += extra[local];
            if (global[local] != 27) continue;
            long type = v.getOrDefault(1, 255L), value = v.getOrDefault(2, 0L);
            if (type == 6) { // powtorzenia: od kroku "value", lacznie field 4 razy
                List<Step> block = new ArrayList<>(out.subList(starts.get((int) value), out.size()));
                long times = v.getOrDefault(4, 1L);
                starts.add(out.size());
                for (int r = 1; r < times; r++) out.addAll(block);
                continue;
            }
            if (type != 0 && type != 5) throw new IOException("Obsługuję tylko kroki czasowe i otwarte");
            Step s = new Step();
            s.name = name;
            s.open = type == 5;
            s.ms = s.open ? 0 : value;
            if (v.getOrDefault(3, 255L) == 4) {
                s.low = v.getOrDefault(5, 0L);
                s.high = v.getOrDefault(6, 0L);
            }
            starts.add(out.size());
            out.add(s);
        }
        if (out.isEmpty()) throw new IOException("Brak kroków treningu w pliku");
        return out;
    }

    private static long num(byte[] d, int at, int size, boolean big) {
        long r = 0;
        for (int k = 0; k < size; k++) r |= (d[at + k] & 255L) << 8 * (big ? size - 1 - k : k);
        return r;
    }
}
