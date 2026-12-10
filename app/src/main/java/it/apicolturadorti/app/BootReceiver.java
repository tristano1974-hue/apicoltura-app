package it.apicolturadorti.app;
import android.app.AlarmManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.Date;
import java.util.Locale;
public class BootReceiver extends BroadcastReceiver {
 @Override public void onReceive(Context context,Intent intent){
  if(!Intent.ACTION_BOOT_COMPLETED.equals(intent.getAction()))return;
  SQLiteDatabase db=null;Cursor c=null;
  try{java.io.File file=context.getDatabasePath("apicoltura_dorti.db");if(!file.exists())return;db=SQLiteDatabase.openDatabase(file.getPath(),null,SQLiteDatabase.OPEN_READONLY);c=db.rawQuery("SELECT reminder_id,due_date,title,target FROM reminders WHERE done=0",null);AlarmManager am=(AlarmManager)context.getSystemService(Context.ALARM_SERVICE);while(c.moveToNext()){SimpleDateFormat f=new SimpleDateFormat("yyyy-MM-dd",Locale.ITALY);Date date=f.parse(c.getString(1));if(date==null)continue;Calendar cal=Calendar.getInstance();cal.setTime(date);cal.set(Calendar.HOUR_OF_DAY,9);cal.set(Calendar.MINUTE,0);cal.set(Calendar.SECOND,0);if(cal.getTimeInMillis()<=System.currentTimeMillis())continue;Intent r=new Intent(context,ReminderReceiver.class);r.setAction("it.apicolturadorti.REMINDER");r.putExtra("id",c.getString(0));r.putExtra("title",c.getString(2));r.putExtra("target",c.getString(3));PendingIntent p=PendingIntent.getBroadcast(context,c.getString(0).hashCode(),r,PendingIntent.FLAG_UPDATE_CURRENT|PendingIntent.FLAG_IMMUTABLE);am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP,cal.getTimeInMillis(),p);}}
  catch(Exception ignored){}finally{if(c!=null)c.close();if(db!=null)db.close();}
 }
}
