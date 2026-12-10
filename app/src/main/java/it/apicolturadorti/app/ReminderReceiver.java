package it.apicolturadorti.app;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.os.Build;
import androidx.core.app.NotificationCompat;
public class ReminderReceiver extends BroadcastReceiver {
 @Override public void onReceive(Context context,Intent intent){
  if(Build.VERSION.SDK_INT>=33 && context.checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS)!=android.content.pm.PackageManager.PERMISSION_GRANTED)return;
  String title=intent.getStringExtra("title");String target=intent.getStringExtra("target");String id=intent.getStringExtra("id");
  if(Build.VERSION.SDK_INT>=26){NotificationChannel c=new NotificationChannel("dorti_reminders","Promemoria apistici",NotificationManager.IMPORTANCE_DEFAULT);((NotificationManager)context.getSystemService(Context.NOTIFICATION_SERVICE)).createNotificationChannel(c);}
  Intent launch=context.getPackageManager().getLaunchIntentForPackage(context.getPackageName());PendingIntent pi=PendingIntent.getActivity(context,0,launch,PendingIntent.FLAG_UPDATE_CURRENT|PendingIntent.FLAG_IMMUTABLE);
  Notification n=new NotificationCompat.Builder(context,"dorti_reminders").setSmallIcon(android.R.drawable.ic_dialog_info).setContentTitle(title==null?"Promemoria apistico":title).setContentText(target==null?"Attività in apiario":target).setStyle(new NotificationCompat.BigTextStyle().bigText(target==null?"Attività in apiario":target)).setContentIntent(pi).setAutoCancel(true).build();
  ((NotificationManager)context.getSystemService(Context.NOTIFICATION_SERVICE)).notify(id==null?1:id.hashCode(),n);
 }
}
