package com.featuresgate.baqi;
import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.os.Build;
import android.os.Bundle;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.webkit.*;
import android.view.Window;
import android.net.Uri;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;

public class MainActivity extends Activity {
  WebView web; ValueCallback<Uri[]> chooser; String exportContent;
  @Override public void onCreate(Bundle b) {
    super.onCreate(b); Quick.recover(this); requestWindowFeature(Window.FEATURE_NO_TITLE);
    web=new WebView(this); web.setBackgroundColor(0xff101b2c);
    WebSettings s=web.getSettings(); s.setJavaScriptEnabled(true);s.setSupportZoom(false);s.setBuiltInZoomControls(false);s.setDisplayZoomControls(false);s.setDomStorageEnabled(true);s.setAllowFileAccess(true);s.setAllowContentAccess(true);s.setAllowFileAccessFromFileURLs(false);s.setAllowUniversalAccessFromFileURLs(false);
    web.setWebChromeClient(new WebChromeClient(){@Override public boolean onShowFileChooser(WebView v,ValueCallback<Uri[]> cb,FileChooserParams params){if(chooser!=null)chooser.onReceiveValue(null);chooser=cb;Intent i=new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("application/json");try{startActivityForResult(i,53);return true;}catch(Exception e){chooser=null;cb.onReceiveValue(null);return true;}}});
    web.setWebViewClient(new WebViewClient(){
      @Override public boolean shouldOverrideUrlLoading(WebView v,WebResourceRequest r){return !"file:///android_asset/index.html".equals(r.getUrl().toString());}
      @Override public void onPageFinished(WebView v,String url){refresh();if(getIntent().getBooleanExtra("quick",false))quickOpen();Quick.syncService(MainActivity.this);Quick.refresh(MainActivity.this,null,null);offerNotifications();}
    });
    web.addJavascriptInterface(new Bridge(),"BaqiNative");setContentView(web);web.loadUrl("file:///android_asset/index.html");
  }
  private void offerNotifications(){if(Quick.hasNotificationChoice(this))return;if(Build.VERSION.SDK_INT>=33&&checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)!=PackageManager.PERMISSION_GRANTED){Quick.setEnabled(this,false);requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS},17);}else{Quick.setEnabled(this,true);Quick.syncService(this);Quick.refresh(this,null,null);}}
  private void refresh(){if(web!=null)web.evaluateJavascript("window.baqiRefresh && window.baqiRefresh()",null);}
  @Override public void onResume(){super.onResume();refresh();Quick.syncService(this);Quick.refresh(this,null,null);}
  @Override public void onWindowFocusChanged(boolean focus){super.onWindowFocusChanged(focus);if(focus)refresh();}
  @Override public void onNewIntent(Intent i){super.onNewIntent(i);setIntent(i);refresh();if(i.getBooleanExtra("quick",false))quickOpen();}
  private void quickOpen(){if(web!=null)web.evaluateJavascript("window.baqiQuickOpen && window.baqiQuickOpen()",null);}
  @Override public void onRequestPermissionsResult(int c,String[] p,int[] g){super.onRequestPermissionsResult(c,p,g);if(c==17&&g.length>0&&g[0]==PackageManager.PERMISSION_GRANTED){Quick.setEnabled(this,true);Quick.syncService(this);Quick.refresh(this,null,null);}}
  @Override protected void onActivityResult(int request,int result,Intent i){super.onActivityResult(request,result,i);if(request==53&&chooser!=null){chooser.onReceiveValue(result==RESULT_OK&&i!=null&&i.getData()!=null?new Uri[]{i.getData()}:null);chooser=null;}if(request==54){if(result==RESULT_OK&&i!=null&&i.getData()!=null&&exportContent!=null){try(OutputStream out=getContentResolver().openOutputStream(i.getData())){if(out==null)throw new java.io.IOException();out.write(exportContent.getBytes(StandardCharsets.UTF_8));android.widget.Toast.makeText(this,"تم حفظ الملف",android.widget.Toast.LENGTH_SHORT).show();}catch(Exception e){android.widget.Toast.makeText(this,"تعذر حفظ الملف",android.widget.Toast.LENGTH_SHORT).show();}}exportContent=null;}}
  public class Bridge {
 @JavascriptInterface public boolean setEndReminder(long end){return Quick.setEnd(MainActivity.this,end);}
 @JavascriptInterface public void cancelEndReminder(){Quick.cancelEnd(MainActivity.this);}
    @JavascriptInterface public void exportFile(String name,String content,String type){runOnUiThread(()->{exportContent=content;try{startActivityForResult(new Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType(type).putExtra(Intent.EXTRA_TITLE,name),54);}catch(Exception e){exportContent=null;}});}
    @JavascriptInterface public String getState(){return Quick.getState(MainActivity.this);}
    @JavascriptInterface public boolean commitState(String expected,String next){boolean ok=Quick.commit(MainActivity.this,expected,next);if(ok)runOnUiThread(()->{Quick.syncService(MainActivity.this);Quick.refresh(MainActivity.this,null,null);});return ok;}
    @JavascriptInterface public void configureNotifications(){runOnUiThread(()->new AlertDialog.Builder(MainActivity.this).setTitle("التسجيل من الإشعارات").setMessage("باقي يفضل شغال في الخلفية ويعرض إشعار التسجيل السريع حتى بعد إغلاق الواجهة، طالما الإشعارات مفعلة. اضغط احسب استهلاكي بعد انتهاء الاستخدام. يمكنك إيقاف الإشعارات هنا.").setPositiveButton("تفعيل",(d,w)->{if(Build.VERSION.SDK_INT>=33&&checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)!=PackageManager.PERMISSION_GRANTED)requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS},17);else{Quick.setEnabled(MainActivity.this,true);Quick.syncService(MainActivity.this);Quick.refresh(MainActivity.this,null,null);}}).setNegativeButton("إيقاف",(d,w)->{Quick.setEnabled(MainActivity.this,false);Quick.syncService(MainActivity.this);Quick.refresh(MainActivity.this,null,null);}).setNeutralButton("إلغاء",null).show());}
  }
}
