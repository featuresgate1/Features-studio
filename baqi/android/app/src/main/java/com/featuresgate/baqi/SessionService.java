package com.featuresgate.baqi;
import android.app.*;import android.content.*;import android.os.*;import android.content.pm.ServiceInfo;
public class SessionService extends Service {
 static volatile boolean alive=false;private final Handler h=new Handler(Looper.getMainLooper());private boolean registered=false;
 private final BroadcastReceiver screen=new BroadcastReceiver(){@Override public void onReceive(Context c,Intent i){if(Intent.ACTION_SCREEN_OFF.equals(i.getAction())||Intent.ACTION_SHUTDOWN.equals(i.getAction())){Quick.checkpoint(c,true);Quick.refresh(c,null,null);}}};
 private final Runnable task=new Runnable(){public void run(){if(Quick.session(Quick.state(SessionService.this))==null){stopSelf();return;}PowerManager p=getSystemService(PowerManager.class);boolean off=p==null||!p.isInteractive();Quick.checkpoint(SessionService.this,off);Quick.remind(SessionService.this);Quick.refresh(SessionService.this,null,null);h.postDelayed(this,5000);}};
 @Override public void onCreate(){super.onCreate();alive=true;IntentFilter f=new IntentFilter(Intent.ACTION_SCREEN_OFF);f.addAction(Intent.ACTION_SHUTDOWN);if(Build.VERSION.SDK_INT>=33)registerReceiver(screen,f,Context.RECEIVER_NOT_EXPORTED);else registerReceiver(screen,f);registered=true;}
 @Override public int onStartCommand(Intent i,int flags,int startId){Notification n=Quick.sessionNote(this,null);if(Build.VERSION.SDK_INT>=34)startForeground(Quick.SESSION,n,ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE);else startForeground(Quick.SESSION,n);if(i==null){alive=false;Quick.recover(this);alive=true;}h.removeCallbacks(task);h.post(task);return START_NOT_STICKY;}
 @Override public IBinder onBind(Intent i){return null;}@Override public void onDestroy(){h.removeCallbacks(task);Quick.checkpoint(this,true);if(registered)unregisterReceiver(screen);alive=false;stopForeground(STOP_FOREGROUND_REMOVE);super.onDestroy();Quick.refresh(this,null,null);}
}
