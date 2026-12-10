package it.apicolturadorti.app;

import android.app.Activity;
import android.app.AlarmManager;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.print.PrintManager;
import android.print.PrintAttributes;
import android.content.ContentValues;
import android.content.Context;
import android.content.Intent;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteOpenHelper;
import android.graphics.Bitmap;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.webkit.JavascriptInterface;
import android.webkit.WebChromeClient;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.util.Base64;
import com.google.zxing.BarcodeFormat;
import com.google.zxing.MultiFormatWriter;
import com.google.zxing.common.BitMatrix;
import com.google.zxing.integration.android.IntentIntegrator;
import com.google.zxing.integration.android.IntentResult;
import com.journeyapps.barcodescanner.CaptureActivity;
import java.io.ByteArrayOutputStream;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Calendar;
import java.util.Locale;
import org.json.JSONArray;
import org.json.JSONObject;

public class MainActivity extends Activity {
    private WebView webView;
    private Store store;
    private static final String CHANNEL_ID = "dorti_reminders";

    private class Store extends SQLiteOpenHelper {
        Store() { super(MainActivity.this, "apicoltura_dorti.db", null, 2); }
        @Override public void onCreate(SQLiteDatabase db) { createSchema(db); }
        @Override public void onUpgrade(SQLiteDatabase db, int oldVersion, int newVersion) { createSchema(db); }
        private void createSchema(SQLiteDatabase db) {
            db.execSQL("CREATE TABLE IF NOT EXISTS app_state (state_key TEXT PRIMARY KEY NOT NULL, state_value TEXT NOT NULL, updated_at TEXT DEFAULT CURRENT_TIMESTAMP)");
            db.execSQL("CREATE TABLE IF NOT EXISTS apiaries (apiary_id TEXT PRIMARY KEY, official_code TEXT UNIQUE, name TEXT NOT NULL UNIQUE, locality TEXT, municipality TEXT, province TEXT, gps TEXT, status TEXT, payload TEXT NOT NULL)");
            db.execSQL("CREATE TABLE IF NOT EXISTS families (family_id TEXT PRIMARY KEY, current_hive_id TEXT, apiary_id TEXT, status TEXT, payload TEXT NOT NULL)");
            db.execSQL("CREATE TABLE IF NOT EXISTS queens (queen_id TEXT PRIMARY KEY, family_id TEXT NOT NULL, marking_year INTEGER, marking_color TEXT, origin TEXT, payload TEXT NOT NULL)");
            db.execSQL("CREATE TABLE IF NOT EXISTS hives (hive_id TEXT PRIMARY KEY, code TEXT NOT NULL UNIQUE, apiary_id TEXT, family_id TEXT, status TEXT, queen_year INTEGER, payload TEXT NOT NULL, FOREIGN KEY(apiary_id) REFERENCES apiaries(apiary_id) ON UPDATE CASCADE ON DELETE SET NULL, FOREIGN KEY(family_id) REFERENCES families(family_id))");
            db.execSQL("CREATE TABLE IF NOT EXISTS colonies (colony_id TEXT PRIMARY KEY, code TEXT NOT NULL UNIQUE, apiary_id TEXT, source_hive_id TEXT, status TEXT, payload TEXT NOT NULL, FOREIGN KEY(apiary_id) REFERENCES apiaries(apiary_id), FOREIGN KEY(source_hive_id) REFERENCES hives(hive_id))");
            db.execSQL("CREATE TABLE IF NOT EXISTS queen_events (event_id TEXT PRIMARY KEY, hive_code TEXT, event_date TEXT, event_type TEXT, payload TEXT NOT NULL)");
            db.execSQL("CREATE TABLE IF NOT EXISTS visits (visit_id TEXT PRIMARY KEY, hive_code TEXT, apiary_name TEXT, visit_date TEXT, payload TEXT NOT NULL)");
            db.execSQL("CREATE TABLE IF NOT EXISTS movements (movement_id TEXT PRIMARY KEY, movement_date TEXT, source_hive_code TEXT, destination_code TEXT, payload TEXT NOT NULL)");
            db.execSQL("CREATE TABLE IF NOT EXISTS honey_batches (batch_id TEXT PRIMARY KEY, lot_code TEXT NOT NULL UNIQUE, apiary_name TEXT, harvest_date TEXT, honey_type TEXT, kg REAL, payload TEXT NOT NULL)");
            db.execSQL("CREATE TABLE IF NOT EXISTS reminders (reminder_id TEXT PRIMARY KEY, due_date TEXT, title TEXT, target TEXT, done INTEGER, payload TEXT NOT NULL)");
            db.execSQL("CREATE TABLE IF NOT EXISTS records (record_id TEXT PRIMARY KEY, section TEXT NOT NULL, payload TEXT NOT NULL)");
            db.execSQL("CREATE INDEX IF NOT EXISTS idx_hives_apiary ON hives(apiary_id)");
            db.execSQL("CREATE INDEX IF NOT EXISTS idx_visits_hive_date ON visits(hive_code, visit_date)");
            db.execSQL("CREATE INDEX IF NOT EXISTS idx_batches_date ON honey_batches(harvest_date)");
        }
        @JavascriptInterface public String getItem(String key) {
            Cursor c = getReadableDatabase().rawQuery("SELECT state_value FROM app_state WHERE state_key=?", new String[]{key});
            try { return c.moveToFirst() ? c.getString(0) : null; } finally { c.close(); }
        }
        @JavascriptInterface public void setItem(String key, String value) {
            ContentValues v = new ContentValues(); v.put("state_key", key); v.put("state_value", value); v.put("updated_at", new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.ITALY).format(new Date()));
            getWritableDatabase().insertWithOnConflict("app_state", null, v, SQLiteDatabase.CONFLICT_REPLACE);
        }
        @JavascriptInterface public void removeItem(String key) { getWritableDatabase().delete("app_state", "state_key=?", new String[]{key}); }
        @JavascriptInterface public void clear() { getWritableDatabase().delete("app_state", null, null); }
        @JavascriptInterface public void sync(String json) {
            SQLiteDatabase d = getWritableDatabase();
            try {
                JSONObject root = new JSONObject(json); d.beginTransaction();
                String[] tables = {"apiaries","hives","families","queens","colonies","queen_events","visits","movements","honey_batches","reminders","records"};
                for (String t: tables) d.delete(t, null, null);
                JSONArray arr = root.optJSONArray("apiaries");
                if (arr != null) for(int i=0;i<arr.length();i++) { JSONObject o=arr.optJSONObject(i); if(o==null)continue; String name=o.optString("name"); ContentValues v=new ContentValues(); v.put("apiary_id", stable("apiary",name)); v.put("official_code", nullable(o.optString("code"))); v.put("name",name); v.put("locality",o.optString("location")); v.put("municipality",o.optString("municipality")); v.put("province",o.optString("province")); v.put("gps",o.optString("gps")); v.put("status",o.optString("status")); v.put("payload",o.toString()); d.insertWithOnConflict("apiaries",null,v,SQLiteDatabase.CONFLICT_REPLACE); }
                arr=root.optJSONArray("hives"); if(arr!=null)for(int i=0;i<arr.length();i++){JSONObject o=arr.optJSONObject(i);if(o==null)continue;String hid=String.valueOf(o.opt("id"));String fid="family:"+hid;ContentValues fam=new ContentValues();fam.put("family_id",fid);fam.put("current_hive_id",hid);fam.put("apiary_id",o.optString("apiary").isEmpty()?null:stable("apiary",o.optString("apiary")));fam.put("status",o.optString("status"));fam.put("payload",o.toString());d.insertWithOnConflict("families",null,fam,SQLiteDatabase.CONFLICT_REPLACE);if(o.optInt("queenYear")>0){ContentValues q=new ContentValues();q.put("queen_id","queen:"+hid);q.put("family_id",fid);q.put("marking_year",o.optInt("queenYear"));q.put("marking_color",o.optString("queenColor"));q.put("origin",o.optString("queenNote"));q.put("payload",o.toString());d.insertWithOnConflict("queens",null,q,SQLiteDatabase.CONFLICT_REPLACE);}ContentValues v=new ContentValues();v.put("hive_id",hid);v.put("code",o.optString("code"));v.put("apiary_id",o.optString("apiary").isEmpty()?null:stable("apiary",o.optString("apiary")));v.put("family_id",fid);v.put("status",o.optString("status"));v.put("queen_year",o.optInt("queenYear"));v.put("payload",o.toString());d.insertWithOnConflict("hives",null,v,SQLiteDatabase.CONFLICT_REPLACE);}
                syncColonies(root,d); syncQueenEvents(root,d); syncVisits(root,d); syncMovements(root,d);
                arr=root.optJSONArray("honeyBatches");if(arr!=null)for(int i=0;i<arr.length();i++){JSONObject o=arr.optJSONObject(i);if(o==null)continue;ContentValues v=new ContentValues();v.put("batch_id",String.valueOf(i)+":"+o.optString("lot"));v.put("lot_code",o.optString("lot"));v.put("apiary_name",o.optString("apiary"));v.put("harvest_date",o.optString("date"));v.put("honey_type",o.optString("type"));v.put("kg",o.optDouble("kg"));v.put("payload",o.toString());d.insertWithOnConflict("honey_batches",null,v,SQLiteDatabase.CONFLICT_REPLACE);}
                arr=root.optJSONArray("reminders");if(arr!=null)for(int i=0;i<arr.length();i++){JSONObject o=arr.optJSONObject(i);if(o==null)continue;ContentValues v=new ContentValues();v.put("reminder_id",o.optString("id",String.valueOf(i)));v.put("due_date",o.optString("date"));v.put("title",o.optString("title"));v.put("target",o.optString("target"));v.put("done",o.optBoolean("done")?1:0);v.put("payload",o.toString());d.insertWithOnConflict("reminders",null,v,SQLiteDatabase.CONFLICT_REPLACE);}
                String[] keys={"nucleiSales","supplies","swarmChecks","stores","blooms","weightLogs","treatments","harvest","stock","sales","expenses","photos"};for(String key:keys){arr=root.optJSONArray(key);if(arr!=null)for(int i=0;i<arr.length();i++){JSONObject o=arr.optJSONObject(i);if(o==null)continue;ContentValues v=new ContentValues();v.put("record_id",key+":"+i);v.put("section",key);v.put("payload",o.toString());d.insert("records",null,v);}}
                d.setTransactionSuccessful();
            } catch(Exception ignored) { } finally { if(d.inTransaction())d.endTransaction(); }
        }
        private JSONArray array(JSONObject root,String key){JSONArray a=root.optJSONArray(key);return a==null?new JSONArray():a;}
        private void syncColonies(JSONObject root,SQLiteDatabase d){JSONArray ar=array(root,"nuclei");for(int i=0;i<ar.length();i++){JSONObject o=ar.optJSONObject(i);if(o==null)continue;ContentValues v=new ContentValues();v.put("colony_id",o.optString("id","nucleo:"+i));v.put("code",o.optString("code"));v.put("apiary_id",o.optString("apiary").isEmpty()?null:stable("apiary",o.optString("apiary")));v.put("source_hive_id",o.has("sourceHiveId")?String.valueOf(o.opt("sourceHiveId")):null);v.put("status",o.optString("status"));v.put("payload",o.toString());d.insertWithOnConflict("colonies",null,v,SQLiteDatabase.CONFLICT_REPLACE);}}
        private void syncQueenEvents(JSONObject root,SQLiteDatabase d){JSONArray ar=array(root,"queenEvents");for(int i=0;i<ar.length();i++){JSONObject o=ar.optJSONObject(i);if(o==null)continue;ContentValues v=new ContentValues();v.put("event_id",o.optString("id","queen:"+i));v.put("hive_code",o.optString("hive"));v.put("event_date",o.optString("date"));v.put("event_type",o.optString("event"));v.put("payload",o.toString());d.insert("queen_events",null,v);}}
        private void syncVisits(JSONObject root,SQLiteDatabase d){JSONArray ar=array(root,"visits");for(int i=0;i<ar.length();i++){JSONObject o=ar.optJSONObject(i);if(o==null)continue;ContentValues v=new ContentValues();v.put("visit_id",o.optString("id","visit:"+i));v.put("hive_code",o.optString("hive"));v.put("apiary_name",o.optString("apiary"));v.put("visit_date",o.optString("date"));v.put("payload",o.toString());d.insert("visits",null,v);}}
        private void syncMovements(JSONObject root,SQLiteDatabase d){JSONArray ar=array(root,"nucleusCreations");for(int i=0;i<ar.length();i++){JSONObject o=ar.optJSONObject(i);if(o==null)continue;ContentValues v=new ContentValues();v.put("movement_id","nucleus:"+o.optString("id",String.valueOf(i)));v.put("movement_date",o.optString("date"));v.put("source_hive_code",o.optString("sourceHiveCode"));v.put("destination_code",o.optString("nucleusCode"));v.put("payload",o.toString());d.insertWithOnConflict("movements",null,v,SQLiteDatabase.CONFLICT_REPLACE);}JSONArray moves=array(root,"movements");for(int i=0;i<moves.length();i++){JSONObject o=moves.optJSONObject(i);if(o==null)continue;ContentValues v=new ContentValues();v.put("movement_id","hive:"+o.optString("id",String.valueOf(i)));v.put("movement_date",o.optString("date"));v.put("source_hive_code",o.optString("from"));v.put("destination_code",o.optString("to"));v.put("payload",o.toString());d.insertWithOnConflict("movements",null,v,SQLiteDatabase.CONFLICT_REPLACE);}}
        private String stable(String kind,String s){return kind+":"+s.trim().toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]+","-");}
        private String nullable(String s){return s==null||s.trim().isEmpty()?null:s.trim();}
    }

    public class NativeBridge {
        @JavascriptInterface public String makeQr(String value) {
            try { BitMatrix matrix=new MultiFormatWriter().encode(value, BarcodeFormat.QR_CODE, 600, 600); Bitmap bmp=Bitmap.createBitmap(600,600,Bitmap.Config.RGB_565);for(int y=0;y<600;y++)for(int x=0;x<600;x++)bmp.setPixel(x,y,matrix.get(x,y)?0xff000000:0xffffffff);ByteArrayOutputStream out=new ByteArrayOutputStream();bmp.compress(Bitmap.CompressFormat.PNG,100,out);return "data:image/png;base64,"+Base64.encodeToString(out.toByteArray(),Base64.NO_WRAP); } catch(Exception e){return "";}
        }
        @JavascriptInterface public void scanQr() { runOnUiThread(()->startQrScanner()); }
        @JavascriptInterface public void printHtml(String html) { runOnUiThread(()->{ try { WebView printView=new WebView(MainActivity.this); String job="Apicoltura Dorti - Etichette QR"; printView.setWebViewClient(new WebViewClient(){ @Override public void onPageFinished(WebView view,String url){ try { PrintManager pm=(PrintManager)getSystemService(Context.PRINT_SERVICE); pm.print(job,view.createPrintDocumentAdapter(job),new PrintAttributes.Builder().setMediaSize(PrintAttributes.MediaSize.ISO_A4).setResolution(new PrintAttributes.Resolution("qr","QR",300,300)).setMinMargins(PrintAttributes.Margins.NO_MARGINS).build()); } catch(Exception e){android.widget.Toast.makeText(MainActivity.this,"Impossibile avviare la stampa: "+e.getMessage(),android.widget.Toast.LENGTH_LONG).show();} } }); printView.loadDataWithBaseURL(null,html,"text/HTML","UTF-8",null); } catch(Exception e) { android.widget.Toast.makeText(MainActivity.this,"Impossibile avviare la stampa: "+e.getMessage(),android.widget.Toast.LENGTH_LONG).show(); } }); }
        @JavascriptInterface public void scheduleReminder(String id,String date,String title,String target) { runOnUiThread(()->schedule(id,date,title,target)); }
        @JavascriptInterface public void cancelReminder(String id) { Intent i=new Intent(MainActivity.this,ReminderReceiver.class);i.setAction("it.apicolturadorti.REMINDER");PendingIntent p=PendingIntent.getBroadcast(MainActivity.this,id.hashCode(),i,PendingIntent.FLAG_UPDATE_CURRENT|PendingIntent.FLAG_IMMUTABLE);((AlarmManager)getSystemService(ALARM_SERVICE)).cancel(p); }
    }

    private void startQrScanner() {
        IntentIntegrator scanner = new IntentIntegrator(this);
        scanner.setDesiredBarcodeFormats(IntentIntegrator.QR_CODE);
        scanner.setPrompt("Inquadra il QR code applicato sull'arnia");
        scanner.setBeepEnabled(false);
        scanner.setOrientationLocked(false);
        scanner.setCaptureActivity(CaptureActivity.class);
        scanner.initiateScan();
    }

    @Override protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        IntentResult result = IntentIntegrator.parseActivityResult(requestCode, resultCode, data);
        if (result != null) {
            if (result.getContents() != null && webView != null) {
                String value = JSONObject.quote(result.getContents());
                webView.evaluateJavascript("if(window.handleQrScan){window.handleQrScan(" + value + ");}", null);
            }
            return;
        }
        super.onActivityResult(requestCode, resultCode, data);
    }

    private void schedule(String id,String date,String title,String target) {
        try { java.text.SimpleDateFormat f=new java.text.SimpleDateFormat("yyyy-MM-dd",Locale.ITALY);f.setLenient(false);Date parsed=f.parse(date);if(parsed==null)return;java.util.Calendar cal=java.util.Calendar.getInstance();cal.setTime(parsed);cal.set(java.util.Calendar.HOUR_OF_DAY,9);cal.set(java.util.Calendar.MINUTE,0);cal.set(java.util.Calendar.SECOND,0);if(cal.getTimeInMillis()<=System.currentTimeMillis()){Calendar today=Calendar.getInstance();if(today.get(Calendar.YEAR)==cal.get(Calendar.YEAR)&&today.get(Calendar.DAY_OF_YEAR)==cal.get(Calendar.DAY_OF_YEAR))cal.setTimeInMillis(System.currentTimeMillis()+60000L);else return;}
            Intent i=new Intent(this,ReminderReceiver.class);i.setAction("it.apicolturadorti.REMINDER");i.putExtra("title",title);i.putExtra("target",target);i.putExtra("id",id);PendingIntent p=PendingIntent.getBroadcast(this,id.hashCode(),i,PendingIntent.FLAG_UPDATE_CURRENT|PendingIntent.FLAG_IMMUTABLE);AlarmManager am=(AlarmManager)getSystemService(ALARM_SERVICE);if(Build.VERSION.SDK_INT>=23)am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP,cal.getTimeInMillis(),p);else am.set(AlarmManager.RTC_WAKEUP,cal.getTimeInMillis(),p);
        }catch(Exception ignored){}
    }
    private void createChannel(){if(Build.VERSION.SDK_INT>=26){NotificationChannel c=new NotificationChannel(CHANNEL_ID,"Promemoria apistici",NotificationManager.IMPORTANCE_DEFAULT);c.setDescription("Promemoria per visite e attività in apiario");((NotificationManager)getSystemService(NOTIFICATION_SERVICE)).createNotificationChannel(c);}}
    @Override public void onCreate(Bundle savedInstanceState) { super.onCreate(savedInstanceState);store=new Store();createChannel();getWindow().setStatusBarColor(android.graphics.Color.rgb(59,40,24));getWindow().setNavigationBarColor(android.graphics.Color.rgb(59,40,24));webView=new WebView(this);webView.setBackgroundColor(android.graphics.Color.rgb(251,247,237));WebSettings s=webView.getSettings();s.setJavaScriptEnabled(true);s.setDomStorageEnabled(true);s.setDatabaseEnabled(true);s.setAllowFileAccess(true);s.setAllowContentAccess(false);s.setJavaScriptCanOpenWindowsAutomatically(false);s.setSupportMultipleWindows(false);webView.addJavascriptInterface(store,"DortiSQLite");webView.addJavascriptInterface(new NativeBridge(),"DortiNative");webView.setWebChromeClient(new WebChromeClient());webView.setWebViewClient(new WebViewClient());setContentView(webView);java.util.ArrayList<String> perms=new java.util.ArrayList<>();
        if(checkSelfPermission(android.Manifest.permission.CAMERA)!=android.content.pm.PackageManager.PERMISSION_GRANTED)perms.add(android.Manifest.permission.CAMERA);
        if(Build.VERSION.SDK_INT>=33 && checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS)!=android.content.pm.PackageManager.PERMISSION_GRANTED)perms.add(android.Manifest.permission.POST_NOTIFICATIONS);
        if(!perms.isEmpty())requestPermissions(perms.toArray(new String[0]),501);
        webView.loadUrl("file:///android_asset/index.html"); }
    @Override public void onBackPressed(){if(webView!=null&&webView.canGoBack())webView.goBack();else super.onBackPressed();}
    @Override protected void onDestroy(){if(webView!=null)webView.destroy();if(store!=null)store.close();super.onDestroy();}
}
