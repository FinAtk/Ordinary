package org.ordinary.extraction.fixture;

import android.app.Activity;
import android.content.Context;
import android.content.SharedPreferences;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.os.Bundle;
import java.io.File;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import org.json.JSONObject;

/** Disposable fixture only. No Ordinary data, backup agent, network or account. */
public final class Probe extends Activity {
    private static final String FILE = "ordinary-extraction-sentinel.txt";
    private static final String DB = "ordinary-extraction-sentinel.db";
    private static final String PREF = "ordinary-extraction-sentinel";
    private static final String KEY = "sentinel";

    private static String status(String actual, String expected) {
        return actual == null ? "absent" : actual.equals(expected) ? "match" : "different";
    }

    private static void write(File file, String value) throws Exception {
        try (FileOutputStream out = new FileOutputStream(file)) {
            out.write(value.getBytes(StandardCharsets.UTF_8));
            out.getFD().sync();
        }
    }

    private static String read(File file) throws Exception {
        return file.exists() ? new String(Files.readAllBytes(file.toPath()), StandardCharsets.UTF_8) : null;
    }

    private static String fileCheck(File dir, String expected, boolean seed) throws Exception {
        if (dir == null || !dir.isDirectory()) throw new IllegalStateException("storage domain unavailable");
        File target = new File(dir, FILE);
        if (seed) write(target, expected);
        return status(read(target), expected);
    }

    private static String databaseCheck(Context c, String expected, boolean seed) {
        File target = c.getDatabasePath(DB);
        if (seed) {
            try (SQLiteDatabase db = c.openOrCreateDatabase(DB, MODE_PRIVATE, null)) {
                db.execSQL("CREATE TABLE IF NOT EXISTS sample (value TEXT NOT NULL)");
                db.execSQL("DELETE FROM sample");
                db.execSQL("INSERT INTO sample (value) VALUES (?)", new Object[]{expected});
            }
        }
        if (!target.isFile()) return "absent";
        try (SQLiteDatabase db = SQLiteDatabase.openDatabase(target.getPath(), null, SQLiteDatabase.OPEN_READONLY);
             Cursor cursor = db.rawQuery("SELECT value FROM sample", null)) {
            if (!cursor.moveToFirst()) return "different";
            String value = cursor.getString(0);
            return cursor.moveToNext() ? "different" : status(value, expected);
        }
    }

    private static String prefCheck(Context c, String expected, boolean seed) {
        SharedPreferences prefs = c.getSharedPreferences(PREF, MODE_PRIVATE);
        if (seed && !prefs.edit().putString(KEY, expected).commit())
            throw new IllegalStateException("preference commit failed");
        return status(prefs.getString(KEY, null), expected);
    }

    private static void inspect(JSONObject values, Context c, String prefix, String nonce, boolean seed) throws Exception {
        values.put(prefix+"root",fileCheck(c.getDataDir(),nonce+":"+prefix+"root",seed));
        values.put(prefix+"file",fileCheck(c.getFilesDir(),nonce+":"+prefix+"file",seed));
        values.put(prefix+"database",databaseCheck(c,nonce+":"+prefix+"database",seed));
        values.put(prefix+"sharedpref",prefCheck(c,nonce+":"+prefix+"sharedpref",seed));
    }

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        String request = getIntent().getStringExtra("request");
        String nonce = getIntent().getStringExtra("nonce");
        String operation = getIntent().getStringExtra("operation");
        if (request == null || !request.matches("[0-9a-f]{32}") ||
            nonce == null || !nonce.matches("[0-9a-f]{32}") ||
            !("seed".equals(operation) || "inspect".equals(operation))) {
            finish(); return;
        }
        JSONObject result = new JSONObject();
        try {
            result.put("request",request);
            boolean seed = "seed".equals(operation);
            JSONObject values = new JSONObject();
            inspect(values,this,"",nonce,seed);
            inspect(values,createDeviceProtectedStorageContext(),"device_",nonce,seed);
            values.put("external",fileCheck(getExternalFilesDir(null),nonce+":external",seed));
            result.put("values",values);
        } catch (Exception e) {
            try { result.put("error", e.getClass().getSimpleName()+": "+e.getMessage()); }
            catch (Exception ignored) { }
        }
        try {
            // Result itself is explicitly outside backup. Never seed on inspect.
            File dir = getNoBackupFilesDir();
            File staged = new File(dir, "probe-result.tmp");
            write(staged,result.toString());
            if (!staged.renameTo(new File(dir,"probe-result.json")))
                throw new IllegalStateException("result rename failed");
        } catch (Exception e) {
            throw new IllegalStateException("fixture result write failed",e);
        } finally { finish(); }
    }
}
