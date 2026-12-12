package org.example.dastan;

import android.content.Intent;
import android.net.Uri;
import android.provider.DocumentsContract;
import android.text.TextUtils;

import androidx.documentfile.provider.DocumentFile;

import com.getcapacitor.JSArray;
import com.getcapacitor.JSObject;
import com.getcapacitor.Plugin;
import com.getcapacitor.PluginCall;
import com.getcapacitor.PluginMethod;
import com.getcapacitor.annotation.ActivityCallback;
import com.getcapacitor.annotation.CapacitorPlugin;

import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import androidx.activity.result.ActivityResult;

@CapacitorPlugin(name = "DastanNative")
public class DastanNativePlugin extends Plugin {
    private static final String PREFS = "dastan";
    private static final String TREE_URI = "treeUri";

    @PluginMethod
    public void chooseFolder(PluginCall call) {
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE);
        intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION
                | Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION
                | Intent.FLAG_GRANT_PREFIX_URI_PERMISSION);
        startActivityForResult(call, intent, "folderPicked");
    }

@ActivityCallback
private void folderPicked(PluginCall call, ActivityResult result) {
    if (call == null) return;

    Intent data = result.getData();

    if (result.getResultCode() != android.app.Activity.RESULT_OK
            || data == null || data.getData() == null) {
        call.reject("انتخاب پوشه لغو شد.");
        return;
    }

    Uri tree = data.getData();

    int flags = data.getFlags()
            & (Intent.FLAG_GRANT_READ_URI_PERMISSION
            | Intent.FLAG_GRANT_WRITE_URI_PERMISSION);

    try {
        getContext().getContentResolver()
                .takePersistableUriPermission(tree, flags);

        getContext().getSharedPreferences(PREFS, 0)
                .edit()
                .putString(TREE_URI, tree.toString())
                .apply();

        call.resolve(listStories(tree));

    } catch (Exception e) {
        call.reject("ذخیره دسترسی پوشه ممکن نشد.", e);
    }
}

    @PluginMethod
    public void loadStories(PluginCall call) {
        String saved = getContext().getSharedPreferences(PREFS, 0).getString(TREE_URI, null);
        if (saved == null) { call.reject("NO_FOLDER"); return; }
        try { call.resolve(listStories(Uri.parse(saved))); }
        catch (Exception e) { call.reject("خواندن پوشه داستان‌ها ممکن نشد.", e); }
    }

    @PluginMethod
    public void getSavedState(PluginCall call) {
        android.content.SharedPreferences p = getContext().getSharedPreferences(PREFS, 0);
        JSObject out = new JSObject();
        out.put("name", p.getString("lastName", ""));
        out.put("position", p.getLong("position", 0) / 1000.0);
        out.put("duration", p.getLong("duration", 0) / 1000.0);
        out.put("wasPlaying", p.getBoolean("wasPlaying", false));
        call.resolve(out);
    }

    @PluginMethod
    public void saveState(PluginCall call) {
        android.content.SharedPreferences p = getContext().getSharedPreferences(PREFS, 0);
        String name = call.getString("name", "");
        double position = call.getDouble("position", 0.0);
        double duration = call.getDouble("duration", 0.0);
        boolean playing = call.getBoolean("wasPlaying", false);
        p.edit().putString("lastName", name)
                .putLong("position", (long) (position * 1000))
                .putLong("duration", (long) (duration * 1000))
                .putBoolean("wasPlaying", playing).apply();
        call.resolve();
    }

    @PluginMethod
    public void appendLog(PluginCall call) {
        String story = call.getString("name", "");
        String treeText = getContext().getSharedPreferences(PREFS, 0).getString(TREE_URI, null);
        if (TextUtils.isEmpty(story) || treeText == null) { call.reject("پوشه یا شماره داستان مشخص نیست."); return; }
        try {
            DocumentFile folder = DocumentFile.fromTreeUri(getContext(), Uri.parse(treeText));
            if (folder == null || !folder.isDirectory()) throw new IllegalStateException("پوشه در دسترس نیست.");
            DocumentFile log = folder.findFile("log.txt");
            if (log == null) log = folder.createFile("text/plain", "log.txt");
            if (log == null) throw new IllegalStateException("ساخت log.txt ممکن نشد.");
            String stamp = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd,HH:mm"));
            try (OutputStream out = getContext().getContentResolver().openOutputStream(log.getUri(), "wa")) {
                if (out == null) throw new IllegalStateException("باز کردن log.txt ممکن نشد.");
                out.write((story + "," + stamp + "\n").getBytes(StandardCharsets.UTF_8));
                out.flush();
            }
            call.resolve();
        } catch (Exception e) { call.reject("ثبت گزارش انجام نشد.", e); }
    }

    @PluginMethod
    public void play(PluginCall call) {
        String name = call.getString("name");
        double position = call.getDouble("position", 0.0);
        String treeText = getContext().getSharedPreferences(PREFS, 0).getString(TREE_URI, null);
        if (treeText == null || name == null) { call.reject("پوشه یا داستان انتخاب نشده است."); return; }
        DocumentFile folder = DocumentFile.fromTreeUri(getContext(), Uri.parse(treeText));
        DocumentFile target = null;
        if (folder != null && folder.isDirectory()) {
            for (DocumentFile f : folder.listFiles()) {
                if (f.isFile() && (name + ".mkh").equalsIgnoreCase(f.getName())) { target = f; break; }
            }
        }
        if (target == null) { call.reject("فایل داستان پیدا نشد: " + name + ".mkh"); return; }
        Intent service = new Intent(getContext(), DastanPlaybackService.class);
        service.setAction(DastanPlaybackService.ACTION_PLAY);
        service.putExtra("uri", target.getUri().toString());
        service.putExtra("name", name);
        service.putExtra("position", (long) (position * 1000));
        androidx.core.content.ContextCompat.startForegroundService(getContext(), service);
        call.resolve();
    }

    @PluginMethod
    public void pause(PluginCall call) {
        Intent service = new Intent(getContext(), DastanPlaybackService.class);
        service.setAction(DastanPlaybackService.ACTION_PAUSE);
        getContext().startService(service);
        JSObject out = new JSObject();
        DastanPlaybackService s = DastanPlaybackService.instance;
        if (s != null) out.put("position", s.positionSeconds());
        call.resolve(out);
    }

    @PluginMethod
    public void stop(PluginCall call) {
        Intent service = new Intent(getContext(), DastanPlaybackService.class);
        service.setAction(DastanPlaybackService.ACTION_STOP);
        getContext().startService(service);
        call.resolve();
    }

    @PluginMethod
    public void getPlaybackState(PluginCall call) {
        JSObject out = new JSObject();
        DastanPlaybackService s = DastanPlaybackService.instance;
        if (s != null) {
            out.put("position", s.positionSeconds());
            out.put("duration", s.durationSeconds());
            out.put("playing", s.isPlaying());
            out.put("ended", s.consumeEnded());
        } else {
            out.put("position", 0); out.put("duration", 0);
            out.put("playing", false); out.put("ended", false);
        }
        call.resolve(out);
    }

    private JSObject listStories(Uri tree) {
        DocumentFile folder = DocumentFile.fromTreeUri(getContext(), tree);
        if (folder == null || !folder.isDirectory()) throw new IllegalStateException("پوشه انتخاب‌شده معتبر نیست.");
        List<StoryFile> files = new ArrayList<>();
        for (DocumentFile f : folder.listFiles()) {
            String n = f.getName();
            if (!f.isFile() || n == null || !n.toLowerCase().endsWith(".mkh")) continue;
            String stem = n.substring(0, n.length() - 4);
            if (!stem.matches("[0-9]+")) continue;
            try { files.add(new StoryFile(stem, Long.parseLong(stem))); }
            catch (NumberFormatException ignored) { }
        }
        files.sort(Comparator.comparingLong(x -> x.number));
        JSArray arr = new JSArray();
        for (StoryFile f : files) {
            JSObject item = new JSObject(); item.put("name", f.name); item.put("number", f.name); arr.put(item);
        }
        JSObject out = new JSObject(); out.put("stories", arr); return out;
    }

    private static class StoryFile {
        final String name; final long number;
        StoryFile(String name, long number) { this.name = name; this.number = number; }
    }
}
