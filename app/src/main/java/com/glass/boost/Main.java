package com.glass.boost;

import android.app.*;
import android.content.*;
import android.content.pm.*;
import android.os.*;
import android.provider.Settings;
import android.util.DisplayMetrics;
import android.webkit.*;
import android.widget.Toast;
import java.io.*;
import java.lang.reflect.Method;
import java.util.Locale;
import org.json.*;
import rikka.shizuku.Shizuku;

public class Main extends Activity {
  static final String GAME = "com.pubg.imobile";
  WebView web;
  SharedPreferences p;
  String device;
  static final String SIZE = "global display_size_forced", DPI = "secure display_density_forced";
  static final String[] KEYS = {"system peak_refresh_rate", "system min_refresh_rate", "system user_refresh_rate",
    "secure miui_refresh_rate", "global low_power", "global window_animation_scale",
    "global transition_animation_scale", "global animator_duration_scale"};
  final Handler h = new Handler(Looper.getMainLooper());
  final Runnable revert = () -> new Thread(this::resReset).start();

  void save(String k) {
    String[] x = sh("settings get " + k);
    if (x[0].equals("1") && !p.contains("o:" + k)) p.edit().putString("o:" + k, x[1].trim()).apply();
  }
  String back(String k) {
    if (!p.contains("o:" + k)) return "true";
    String v = p.getString("o:" + k, "null");
    return v.equals("null") || v.isEmpty() ? "settings delete " + k : "settings put " + k + " " + v;
  }
  void restore(JSONArray r) {
    StringBuilder c = new StringBuilder("true");
    for (String k : KEYS) c.append(" && ").append(back(k));
    tweak(r, "Screen and animation settings", c.toString());
    try { if (r.getJSONArray(r.length() - 1).getBoolean(1)) for (String k : KEYS) p.edit().remove("o:" + k).apply(); }
    catch (JSONException e) {}
  }
  void resolution(int w, JSONArray r) {
    DisplayMetrics m = new DisplayMetrics();
    getWindowManager().getDefaultDisplay().getRealMetrics(m);
    if (w <= 0 || w >= m.widthPixels) return;
    save(SIZE); save(DPI);
    int hgt = Math.round(m.heightPixels * (float) w / m.widthPixels / 2) * 2;
    if (p.getInt("okres", 0) != w) { p.edit().putBoolean("pending", true).apply(); h.postDelayed(revert, 15000); }
    tweak(r, "Resolution " + w + "x" + hgt, "wm size " + w + "x" + hgt + " && wm density " + (m.densityDpi * w / m.widthPixels));
  }
  boolean resReset() {
    h.removeCallbacks(revert);
    if (!p.contains("o:" + SIZE)) return true;
    if (!shz()) return false;
    String s = p.getString("o:" + SIZE, "null"), d = p.getString("o:" + DPI, "null");
    boolean ok = sh("wm size " + (s.contains(",") ? s.replace(',', 'x') : "reset")
      + " && wm density " + (d.matches("\\d+") ? d : "reset"))[0].equals("1");
    if (ok) p.edit().remove("o:" + SIZE).remove("o:" + DPI).putBoolean("pending", false).apply();
    return ok;
  }
  @JavascriptInterface public void setRes(int w) { p.edit().putInt("res", w).apply(); }
  @JavascriptInterface public void keep(int w) {
    h.removeCallbacks(revert);
    p.edit().putInt("okres", w).putBoolean("pending", false).apply();
  }
  void ping(JSONArray r) throws Exception {
    java.lang.Process pr = Runtime.getRuntime().exec(new String[]{"ping", "-c", "4", "-W", "2", "8.8.8.8"});
    BufferedReader in = new BufferedReader(new InputStreamReader(pr.getInputStream()));
    String l; boolean got = false;
    while ((l = in.readLine()) != null) {
      if (l.contains("packet loss")) row(r, "Packets", true, l.split(",")[2].trim());
      if (l.startsWith("rtt")) { got = true; row(r, "Average ping", true, l.split("=")[1].trim().split("/")[1] + " ms"); }
    }
    if (!got) row(r, "Ping", false, "No reply");
  }

  @Override protected void onCreate(Bundle b) {
    super.onCreate(b);
    p = getSharedPreferences("s", 0);
    device = model();
    getWindow().setStatusBarColor(0xFF0B0D0A);
    getWindow().setNavigationBarColor(0xFF0B0D0A);
    if (p.getBoolean("pending", false)) new Thread(this::resReset).start();
    web = new WebView(this);
    web.setBackgroundColor(0xFF0B0D0A);
    web.getSettings().setJavaScriptEnabled(true);
    web.getSettings().setDomStorageEnabled(true);
    web.addJavascriptInterface(this, "App");
    web.loadUrl("file:///android_asset/index.html");
    setContentView(web);
  }

  String model() {
    try {
      String n = read(Runtime.getRuntime().exec(new String[]{"getprop", "ro.product.marketname"}).getInputStream());
      if (!n.isEmpty()) return n;
    } catch (Exception e) {}
    return Build.MANUFACTURER + " " + Build.MODEL;
  }
  static String read(InputStream in) throws IOException {
    BufferedReader r = new BufferedReader(new InputStreamReader(in));
    String first = r.readLine();
    while (r.readLine() != null) {}
    return first == null ? "" : first;
  }
  boolean shz() {
    try { return Shizuku.pingBinder() && Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED; }
    catch (Exception e) { return false; }
  }
  String[] sh(String cmd) {
    try {
      Method m = Shizuku.class.getDeclaredMethod("newProcess", String[].class, String[].class, String.class);
      m.setAccessible(true);
      java.lang.Process pr = (java.lang.Process) m.invoke(null, new String[]{"sh", "-c", "(" + cmd + ") 2>&1"}, null, null);
      String out = read(pr.getInputStream());
      return new String[]{pr.waitFor() == 0 ? "1" : "0", out};
    } catch (Exception e) { return new String[]{"0", "Command failed"}; }
  }
  NotificationManager nm() { return (NotificationManager) getSystemService(NOTIFICATION_SERVICE); }
  long ram(boolean total) {
    ActivityManager.MemoryInfo m = new ActivityManager.MemoryInfo();
    ((ActivityManager) getSystemService(ACTIVITY_SERVICE)).getMemoryInfo(m);
    return total ? m.totalMem : m.availMem;
  }
  long free() { return new StatFs(Environment.getDataDirectory().getPath()).getAvailableBytes(); }
  static String gb(long b) { return String.format(Locale.US, "%.2f GB", b / 1073741824.0); }
  float maxHz() {
    float h = 60;
    for (android.view.Display.Mode m : getWindowManager().getDefaultDisplay().getSupportedModes()) h = Math.max(h, m.getRefreshRate());
    return Math.round(h);
  }

  @JavascriptInterface public String state() {
    JSONObject o = new JSONObject();
    try {
      Intent i = registerReceiver(null, new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
      o.put("model", device);
      o.put("av", Build.VERSION.RELEASE);
      o.put("hz", (int) maxHz());
      o.put("res", p.getInt("res", 0));
      o.put("pending", p.getBoolean("pending", false));
      o.put("temp", i.getIntExtra("temperature", 0) / 10.0);
      o.put("bat", i.getIntExtra("level", 0) * 100 / i.getIntExtra("scale", 100));
      o.put("ram", gb(ram(false)) + " free of " + gb(ram(true)));
      o.put("rp", 100 - ram(false) * 100 / ram(true));
      o.put("st", gb(free()) + " free");
      o.put("game", getPackageManager().getLaunchIntentForPackage(GAME) != null);
      o.put("dnd", nm().isNotificationPolicyAccessGranted());
      o.put("shz", shz());
      o.put("on", p.getBoolean("on", false));
    } catch (Exception e) {}
    return o.toString();
  }

  @JavascriptInterface public void run(final String a, final String mode) {
    new Thread(() -> {
      JSONArray r = new JSONArray();
      try {
        if (a.equals("boost")) boost(mode, r);
        else if (a.equals("end")) end(r);
        else if (a.equals("ram")) clearRam(r);
        else if (a.equals("ping")) ping(r);
        else clean(r);
      } catch (Exception e) { row(r, "Error", false, e.getClass().getSimpleName()); }
      runOnUiThread(() -> web.evaluateJavascript("done(" + r + ")", null));
    }).start();
  }

  void row(JSONArray r, String name, boolean ok, String info) {
    r.put(new JSONArray().put(name).put(ok).put(info));
  }
  void tweak(JSONArray r, String name, String cmd) {
    String[] x = sh(cmd);
    boolean ok = x[0].equals("1");
    row(r, name, ok, ok ? "Applied" : x[1]);
  }
  String anim(String s) {
    return "settings put global window_animation_scale " + s + " && settings put global transition_animation_scale " + s
      + " && settings put global animator_duration_scale " + s;
  }

  void clearRam(JSONArray r) throws Exception {
    long before = ram(false);
    if (shz()) sh("am kill-all");
    else {
      ActivityManager am = (ActivityManager) getSystemService(ACTIVITY_SERVICE);
      Intent q = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER);
      for (ResolveInfo i : getPackageManager().queryIntentActivities(q, 0)) {
        String n = i.activityInfo.packageName;
        if (!n.equals(getPackageName()) && !n.equals(GAME)) am.killBackgroundProcesses(n);
      }
    }
    Thread.sleep(1500);
    row(r, "Free RAM", true, gb(before) + " → " + gb(ram(false)));
  }

  void boost(String mode, JSONArray r) throws Exception {
    clearRam(r);
    if (nm().isNotificationPolicyAccessGranted()) {
      p.edit().putInt("dnd", nm().getCurrentInterruptionFilter()).apply();
      nm().setInterruptionFilter(NotificationManager.INTERRUPTION_FILTER_PRIORITY);
      row(r, "Do Not Disturb", true, "On");
    } else row(r, "Do Not Disturb", false, "Allow in Settings tab");
    if (shz()) {
      float hz = mode.equals("Cool") ? 60 : maxHz();
      for (String k : KEYS) save(k);
      tweak(r, "Screen " + (int) hz + " Hz", "settings put system peak_refresh_rate " + hz + " && settings put system min_refresh_rate " + hz);
      tweak(r, "HyperOS refresh rate", "settings put secure miui_refresh_rate " + (int) hz + " && settings put system user_refresh_rate " + (int) hz);
      tweak(r, "Battery saver off", "cmd power set-mode 0");
      resolution(p.getInt("res", 0), r);
      tweak(r, "Faster animations", anim(mode.equals("Cool") ? "1" : "0.5"));
      if (mode.equals("Hyper")) {
        tweak(r, "BGMI 80% render (if ROM allows)", "device_config put game_overlay " + GAME + " mode=2,downscaleFactor=0.8");
        tweak(r, "BGMI performance mode", "cmd game mode performance " + GAME);
      }
      p.edit().putBoolean("deep", true).apply();
    } else row(r, "Deep tweaks", false, "Needs Shizuku");
    p.edit().putBoolean("on", true).apply();
  }

  void end(JSONArray r) {
    if (p.getBoolean("deep", false) && !shz()) {
      row(r, "Not ended", false, "Start Shizuku, then end again");
      return;
    }
    if (p.getBoolean("on", false) && nm().isNotificationPolicyAccessGranted()) {
      nm().setInterruptionFilter(p.getInt("dnd", NotificationManager.INTERRUPTION_FILTER_ALL));
      row(r, "Do Not Disturb", true, "Restored");
    }
    if (p.getBoolean("deep", false)) {
      row(r, "Resolution", resReset(), "Original");
      restore(r);
      tweak(r, "BGMI reset", "device_config delete game_overlay " + GAME + "; cmd game mode standard " + GAME);
    }
    p.edit().putBoolean("on", false).putBoolean("deep", false).apply();
  }

  void clean(JSONArray r) throws Exception {
    long before = free();
    del(getCacheDir());
    row(r, "STABLE cache", true, "Cleared");
    if (shz()) tweak(r, "All app caches", "pm trim-caches 999999999999");
    else row(r, "Other app caches", false, "Needs Shizuku");
    Thread.sleep(1000);
    row(r, "Free storage", true, gb(before) + " → " + gb(free()));
  }
  void del(File f) {
    File[] c = f.listFiles();
    if (c != null) for (File x : c) { del(x); x.delete(); }
  }

  @JavascriptInterface public void open(String w) {
    try {
      if (w.equals("dnd")) startActivity(new Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS));
      else if (w.equals("shz") && Shizuku.pingBinder()) Shizuku.requestPermission(1);
      else startActivity(getPackageManager().getLaunchIntentForPackage(w.equals("shz") ? "moe.shizuku.privileged.api" : GAME));
    } catch (Exception e) {
      runOnUiThread(() -> Toast.makeText(this, w.equals("shz") ? "Install and start Shizuku first" : "Not available", Toast.LENGTH_LONG).show());
    }
  }
}
