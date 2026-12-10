package com.volegnar.perfmon;

import java.io.ByteArrayOutputStream;
import java.io.FileInputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;

import android.app.Activity;
import android.app.ActivityManager;
import android.app.AlertDialog;
import android.content.DialogInterface;
import android.graphics.Color;
import android.graphics.Typeface;
import android.os.Bundle;
import android.os.Handler;
import android.text.Spannable;
import android.text.SpannableStringBuilder;
import android.text.TextUtils;
import android.text.style.ForegroundColorSpan;
import android.text.style.StyleSpan;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.Menu;
import android.view.MenuItem;
import android.view.View;
import android.view.ViewGroup;
import android.widget.AdapterView;
import android.widget.BaseAdapter;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;
import android.widget.Toast;

public class MainActivity extends Activity {

    private static final int REFRESH_MS = 2000;
    private static final int PAGE_KB = 4;
	
    private static final int IMPORTANCE_FOREGROUND  = 100;
    private static final int IMPORTANCE_PERCEPTIBLE = 130;
    private static final int IMPORTANCE_VISIBLE     = 200;
    private static final int IMPORTANCE_SERVICE     = 300;
    private static final int IMPORTANCE_CACHED      = 400;

    private static final int MENU_ABOUT_ID = 1;

    private ActivityManager am;
    private final Handler handler = new Handler();

    private TextView summary;
    private Button pauseBtn;
    private RowAdapter adapter;
    private boolean running = true;

    private long lastTotalJiffies = 0;
    private long lastIdleJiffies = 0;
    private final Map<Integer, Long> lastProcTicks = new HashMap<Integer, Long>();

    private final Runnable ticker = new Runnable() {
        public void run() {
            refresh();
            if (running) {
                handler.postDelayed(this, REFRESH_MS);
            }
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        am = (ActivityManager) getSystemService(ACTIVITY_SERVICE);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);

        LinearLayout top = new LinearLayout(this);
        top.setOrientation(LinearLayout.HORIZONTAL);
        top.setGravity(Gravity.CENTER_VERTICAL);

        summary = new TextView(this);
        summary.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        summary.setTextColor(Color.DKGRAY);
        summary.setPadding(12, 8, 12, 8);
        top.addView(summary, new LinearLayout.LayoutParams(
                        0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        pauseBtn = new Button(this);
        pauseBtn.setText("Pause");
        pauseBtn.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) {
                    running = !running;
                    pauseBtn.setText(running ? "Pause" : "Start");
                    handler.removeCallbacks(ticker);
                    if (running) {
                        handler.post(ticker);
                    }
                }
            });
        top.addView(pauseBtn);
        root.addView(top);

        ListView listView = new ListView(this);
        adapter = new RowAdapter();
        listView.setAdapter(adapter);

        listView.setOnItemClickListener(new AdapterView.OnItemClickListener() {
                public void onItemClick(AdapterView<?> parent, View view,
                                        int position, long id) {
                    confirmKill(adapter.rows.get(position));
                }
            });

        root.addView(listView, new LinearLayout.LayoutParams(
                         ViewGroup.LayoutParams.FILL_PARENT, 0, 1f));

        setContentView(root);
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (running) {
            handler.removeCallbacks(ticker);
            handler.post(ticker);
        }
    }

    @Override
    protected void onPause() {
        super.onPause();
        handler.removeCallbacks(ticker);
    }

    private void confirmKill(final Row r) {
        boolean self = (r.pid == android.os.Process.myPid());
        new AlertDialog.Builder(this)
            .setTitle("Kill process?")
            .setMessage(r.title()
                        + (self ? "\n\nThis is perfmon itself,\nthe app will close." : ""))
            .setPositiveButton("Kill", new DialogInterface.OnClickListener() {
                public void onClick(DialogInterface d, int which) {
                    kill(r.pid);
                }
            })
            .setNegativeButton("Cancel", null)
            .show();
    }

    private void kill(final int pid) {
        if (pid == android.os.Process.myPid()) {
            android.os.Process.killProcess(pid);
            return;
        }
        if (!new File("/proc/" + pid).exists()) {
            toast("pid " + pid + " already gone");
            return;
        }

        new Thread(new Runnable() {
                public void run() {
                    final boolean ok = killAsRoot(pid);
                    handler.post(new Runnable() {
                            public void run() {
                                toast(ok ? "Killed pid " + pid
                                      : "Kill failed - was root granted?");
                            }
                        });
                }
            }).start();
    }

    private static boolean killAsRoot(int pid) {
        String[] suPaths = { "su", "/system/xbin/su", "/system/bin/su" };
        for (int i = 0; i < suPaths.length; i++) {
            Process p;
            try {
                p = new ProcessBuilder(suPaths[i]).redirectErrorStream(true).start();
            } catch (IOException e) {
                continue; 
            }
            try {
                OutputStream os = p.getOutputStream();
                os.write(("kill -9 " + pid + "\nexit $?\n").getBytes("US-ASCII"));
                os.close();

                InputStream in = p.getInputStream();
                byte[] buf = new byte[256];
                while (in.read(buf) != -1) {
                }
                return p.waitFor() == 0;
            } catch (Exception e) {
                return false;
            } finally {
                p.destroy();
            }
        }
        return false;
    }

    private void toast(String text) {
        Toast.makeText(getApplicationContext(), text, Toast.LENGTH_SHORT).show();
    }

    @Override
    public boolean onCreateOptionsMenu(Menu menu) {
        menu.add(0, MENU_ABOUT_ID, 0, "About");
        return true;
    }

    @Override
    public boolean onOptionsItemSelected(MenuItem item) {
        if (item.getItemId() == MENU_ABOUT_ID) {
            showAbout();
            return true;
        }
        return super.onOptionsItemSelected(item);
    }

    private void showAbout() {
        SpannableStringBuilder sb = new SpannableStringBuilder();
        sb.append("Colors = Android process importance\n\n");
        colorLine(sb, IMPORTANCE_FOREGROUND,  "app you are using right now");
        colorLine(sb, IMPORTANCE_PERCEPTIBLE, "noticeable, e.g. playing music");
        colorLine(sb, IMPORTANCE_VISIBLE,     "visible, but not in front");
        colorLine(sb, IMPORTANCE_SERVICE,     "running a background service");
        colorLine(sb, IMPORTANCE_CACHED,      "background - killed first when RAM is low");
        sb.append("\nTap a row to kill a process (root).");
        new AlertDialog.Builder(this)
            .setTitle("About perfmon")
            .setMessage(sb)
            .setNeutralButton("OK", null)
            .show();
    }

    private static void colorLine(SpannableStringBuilder sb, int importance,
                                  String meaning) {
        int start = sb.length();
        sb.append(labelFor(importance) + " (" + importance + ")");
        sb.setSpan(new ForegroundColorSpan(colorFor(importance)), start, sb.length(),
                   Spannable.SPAN_EXCLUSIVE_EXCLUSIVE);
        sb.setSpan(new StyleSpan(Typeface.BOLD), start, sb.length(),
                   Spannable.SPAN_EXCLUSIVE_EXCLUSIVE);
        sb.append("  =  " + meaning + "\n");
    }

    private void refresh() {
        List<ActivityManager.RunningAppProcessInfo> apps = am.getRunningAppProcesses();
        if (apps == null || apps.isEmpty()) {
            summary.setText("No running processes");
            return;
        }

        long[] cpu = parseCpuTotal(readFile("/proc/stat"));
        long[] mem = parseMeminfo(readFile("/proc/meminfo"));
        long dTotal = cpu[0] - lastTotalJiffies;

        HashSet<Integer> nowPids = new HashSet<Integer>();
        List<Row> rows = new ArrayList<Row>(apps.size());

        for (ActivityManager.RunningAppProcessInfo info : apps) {
            Row r = new Row();
            r.name = info.processName;
            r.pid = info.pid;
            r.importance = info.importance;
            r.memKb = parseStatmKb(readFile("/proc/" + r.pid + "/statm"));

            long ticks = parseProcTicks(readFile("/proc/" + r.pid + "/stat"));
            if (ticks >= 0) {
                nowPids.add(r.pid);
                Long last = lastProcTicks.put(r.pid, ticks);
                if (last != null && dTotal > 0 && ticks >= last) {
                    r.cpu = 100.0 * (ticks - last) / dTotal;
                }
            }
            rows.add(r);
        }

        lastProcTicks.keySet().retainAll(nowPids);

        double sysCpu = -1;
        if (lastTotalJiffies > 0 && dTotal > 0) {
            sysCpu = 100.0 * (1.0 - (cpu[1] - lastIdleJiffies) / (double) dTotal);
            sysCpu = Math.max(0, Math.min(100, sysCpu));
        }
        lastTotalJiffies = cpu[0];
        lastIdleJiffies = cpu[1];

        Collections.sort(rows, new Comparator<Row>() {
                public int compare(Row a, Row b) {
                    int ra = tierFor(a.importance);
                    int rb = tierFor(b.importance);
                    if (ra != rb) return ra < rb ? -1 : 1;
                    int c = Double.compare(b.cpu, a.cpu);
                    if (c != 0) return c;
                    if (a.memKb != b.memKb) return a.memKb > b.memKb ? -1 : 1;
                    return 0;
                }
            });

        adapter.rows = rows;
        adapter.notifyDataSetChanged();

        summary.setText("CPU " + fmtPct(sysCpu)
                        + "   RAM " + (mem[1] / 1024) + "/" + (mem[0] / 1024) + " MB"
                        + "   " + rows.size() + " procs");
    }

    private static String readFile(String path) {
        FileInputStream in = null;
        try {
            in = new FileInputStream(path);
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buf = new byte[1024];
            int n;
            while ((n = in.read(buf)) > 0) {
                out.write(buf, 0, n);
            }
            return out.toString("UTF-8");
        } catch (IOException e) {
            return null;
        } finally {
            if (in != null) {
                try { in.close(); } catch (IOException e) { /* ignore */ }
            }
        }
    }

    private static long[] parseCpuTotal(String text) {
        long total = 0;
        long idle = 0;
        if (text != null) {
            int nl = text.indexOf('\n');
            String line = (nl >= 0) ? text.substring(0, nl) : text;
            String[] p = line.split("\\s+");
            for (int i = 1; i < p.length; i++) {
                long v;
                try {
                    v = Long.parseLong(p[i]);
                } catch (NumberFormatException e) {
                    break;
                }
                total += v;
                if (i == 4 || i == 5) idle += v;
            }
        }
        return new long[] { total, idle };
    }

    private static long parseProcTicks(String text) {
        if (text == null) return -1;
        int end = text.lastIndexOf(')'); 
        if (end < 0) return -1;
        String[] p = text.substring(end + 1).trim().split("\\s+");

        if (p.length < 13) return -1;
        try {
            return Long.parseLong(p[11]) + Long.parseLong(p[12]);
        } catch (NumberFormatException e) {
            return -1;
        }
    }

    private static long parseStatmKb(String text) {
        if (text == null) return -1;
        String[] f = text.trim().split("\\s+");
        if (f.length < 2) return -1;
        try {
            return Long.parseLong(f[1]) * PAGE_KB;
        } catch (NumberFormatException e) {
            return -1;
        }
    }

    private static long[] parseMeminfo(String text) {
        long total = 0;
        long unused = 0;
        if (text != null) {
            for (String l : text.split("\n")) {
                if (l.startsWith("MemTotal:")) {
                    total = parseKb(l);
                } else if (l.startsWith("MemFree:") || l.startsWith("Buffers:")
                           || l.startsWith("Cached:")) {
                    unused += parseKb(l);
                }
            }
        }
        return new long[] { total, Math.max(0, total - unused) };
    }

    private static long parseKb(String line) {
        String[] f = line.split("\\s+");
        if (f.length < 2) return 0;
        try {
            return Long.parseLong(f[1]);
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    private static String fmtPct(double d) {
        if (d < 0) return "--";
        return (Math.round(d * 10) / 10.0) + "%";
    }

    private static String fmtMem(long kb) {
        if (kb <= 0) return "--";
        double mb = kb / 1024.0;
        if (mb >= 1024.0) {
            return (Math.round(mb / 102.4) / 10.0) + " GB";
        }
        return (Math.round(mb * 10) / 10.0) + " MB";
    }

    private static int tierFor(int importance) {
        if (importance <= 0) return 5;
        if (importance <= IMPORTANCE_FOREGROUND) return 0;
        if (importance <= IMPORTANCE_PERCEPTIBLE) return 1;
        if (importance <= IMPORTANCE_VISIBLE) return 2;
        if (importance <= IMPORTANCE_SERVICE) return 3;
        return 4;
    }

    private static int colorFor(int importance) {
        switch (tierFor(importance)) {
            case 0:  return Color.GREEN;
            case 1:  return Color.YELLOW;
            case 2:  return Color.CYAN;
            case 3:  return Color.MAGENTA;
            case 4:  return Color.DKGRAY;
            default: return Color.GRAY;
        }
    }

    private static String labelFor(int importance) {
        switch (tierFor(importance)) {
            case 0:  return "foreground";
            case 1:  return "perceptible";
            case 2:  return "visible";
            case 3:  return "service";
            case 4:  return "cached";
            default: return "unknown";
        }
    }

    private static class Row {
        String name;
        int pid;
        int importance;
        double cpu = -1;
        long memKb = -1;

        String title() {
            if (name == null || name.length() == 0) return "pid " + pid;
            return name + "   (pid " + pid + ")";
        }
    }

    private static class Holder {
        TextView name;
        TextView details;
    }

    private class RowAdapter extends BaseAdapter {
        List<Row> rows = new ArrayList<Row>();

        public int getCount() {
            return rows.size();
        }

        public Object getItem(int position) {
            return rows.get(position);
        }

        public long getItemId(int position) {
            return position;
        }

        public View getView(int position, View convertView, ViewGroup parent) {
            Holder h;
            if (convertView == null) {
                LinearLayout row = new LinearLayout(MainActivity.this);
                row.setOrientation(LinearLayout.VERTICAL);
                row.setPadding(12, 8, 12, 8);

                h = new Holder();
                h.name = new TextView(MainActivity.this);
                h.name.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
                h.name.setTypeface(Typeface.DEFAULT_BOLD);
                h.name.setSingleLine(true);
                h.name.setEllipsize(TextUtils.TruncateAt.END);
                row.addView(h.name);

                h.details = new TextView(MainActivity.this);
                h.details.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
                h.details.setTextColor(Color.DKGRAY);
                row.addView(h.details);

                row.setTag(h);
                convertView = row;
            } else {
                h = (Holder) convertView.getTag();
            }

            Row r = rows.get(position);
            h.name.setTextColor(colorFor(r.importance));
            h.name.setText(r.title());
            h.details.setText("CPU " + fmtPct(r.cpu)
                              + "   MEM " + fmtMem(r.memKb)
                              + "   [" + labelFor(r.importance) + "]");
            return convertView;
        }
    }
}

