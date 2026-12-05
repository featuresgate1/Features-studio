package com.featuresgate.baqi;
import android.app.*;import android.content.*;import android.os.*;import android.content.pm.ServiceInfo;
public class SessionService extends Service {
 static volatile boolean alive=false;private static volatile SessionService instance;static void wakeLoop(){SessionService s=instance;if(s!=null)s.h.post(()->{s.h.removeCallbacks(s.task);s.h.post(s.task);});}private final Handler h=new Handler(Looper.getMainLooper());private boolean registered=false;
 private final BroadcastReceiver screen=new BroadcastReceiver(){@Override public void onReceive(Context c,Intent i){if(Intent.ACTION_SCREEN_OFF.equals(i.getAction())||Intent.ACTION_SHUTDOWN.equals(i.getAction())){Quick.checkpoint(c,true);Quick.refresh(c,null,null);}}};
 private final Runnable task=new Runnable(){public void run(){
  if(!Quick.keepAlive(SessionService.this)){stopSelf();return;}
  org.json.JSONObject s=Quick.session(Quick.state(SessionService.this));
  if(s!=null){PowerManager p=getSystemService(PowerManager.class);boolean off=p==null||!p.isInteractive();boolean changed=Quick.checkpoint(SessionService.this,off);Quick.remind(SessionService.this);if(changed&&off)Quick.refresh(SessionService.this,null,null);}
  h.postDelayed(this,Quick.running(s)?5000:30000);
 }};
 @Override public void onCreate(){super.onCreate();instance=this;alive=true;IntentFilter f=new IntentFilter(Intent.ACTION_SCREEN_OFF);f.addAction(Intent.ACTION_SHUTDOWN);if(Build.VERSION.SDK_INT>=33)registerReceiver(screen,f,Context.RECEIVER_NOT_EXPORTED);else registerReceiver(screen,f);registered=true;}
 @Override public int onStartCommand(Intent i,int flags,int startId){
  if(i==null){alive=false;Quick.recover(this);alive=true;}
  Notification n=Quick.sessionNote(this,null);if(Build.VERSION.SDK_INT>=34)startForeground(Quick.SESSION,n,ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE);else startForeground(Quick.SESSION,n);
  if(!Quick.keepAlive(this)){stopSelf();return START_NOT_STICKY;}
  Quick.refresh(this,null,null);h.removeCallbacks(task);h.post(task);return START_STICKY;
 }
 @Override public void onTaskRemoved(Intent rootIntent){super.onTaskRemoved(rootIntent);if(Quick.keepAlive(this))Quick.refresh(this,null,null);}
 @Override public IBinder onBind(Intent i){return null;}
 @Override public void onDestroy(){h.removeCallbacks(task);Quick.checkpoint(this,true);if(registered)unregisterReceiver(screen);instance=null;alive=false;stopForeground(STOP_FOREGROUND_REMOVE);super.onDestroy();}
}
