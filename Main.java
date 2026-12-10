package local.landrop;
import android.app.*;
import android.os.*;
import android.content.*;
import android.database.Cursor;
import android.net.Uri;
import android.provider.OpenableColumns;
import android.view.View;
import android.widget.*;
import java.io.*;
import java.net.*;
import java.util.*;
import java.util.concurrent.*;
import org.json.*;

public class Main extends Activity {
 final ExecutorService pool=Executors.newCachedThreadPool();final Handler clock=new Handler(Looper.getMainLooper());
 EditText address,pin,name; TextView status,note; Spinner peers; Button connect,send,refresh; LinearLayout inbox;
 volatile Session session; boolean polling,visible; JSONObject picking; String target;
 ArrayList<String> ids=new ArrayList<>(); final Map<String,Uri> pending=new HashMap<>();String last="";
 static class Session {final String url;String cookie="";Session(String url){this.url=url;}
  HttpURLConnection open(String path,boolean post)throws Exception{
   HttpURLConnection c=(HttpURLConnection)new URL(url+path).openConnection(Proxy.NO_PROXY);
   c.setInstanceFollowRedirects(false);c.setConnectTimeout(6000);c.setReadTimeout(120000);c.setRequestProperty("Cookie",cookie);
   if(post){c.setRequestMethod("POST");c.setDoOutput(true);c.setRequestProperty("Origin",url);}return c;
  }
  String api(String path,JSONObject body)throws Exception{HttpURLConnection c=open(path,body!=null);try{
   if(body!=null){byte[] b=body.toString().getBytes("UTF-8");c.setFixedLengthStreamingMode(b.length);try(OutputStream o=c.getOutputStream()){o.write(b);}}
   if(c.getResponseCode()!=200 && path.startsWith("/update/"))throw new IOException(updateError(c));
   if(c.getResponseCode()!=200)throw new IOException("服务返回 "+c.getResponseCode()+"，请核对地址、配对码和设备状态");
   if(path.equals("/pair"))cookie=c.getHeaderField("Set-Cookie").split(";")[0];
   try(BufferedReader r=new BufferedReader(new InputStreamReader(c.getInputStream(),"UTF-8"))){StringBuilder s=new StringBuilder();String l;while((l=r.readLine())!=null)s.append(l);return s.toString();}
  }finally{c.disconnect();}}
 }
 interface Work {void run() throws Exception;}
 void run(Work w){pool.execute(()->{try{w.run();}catch(Exception e){message("操作失败："+e.getMessage());}});}
 void message(String s){runOnUiThread(()->note.setText(s));}
 LinearLayout box;
 EditText field(String hint,String value){EditText e=new EditText(this);e.setSingleLine();e.setHint(hint);e.setText(value);box.addView(e);return e;}
 Button button(LinearLayout parent,String title,View.OnClickListener click){Button b=new Button(this);b.setText(title);b.setAllCaps(false);b.setTextColor(0xffffffff);b.setBackgroundTintList(android.content.res.ColorStateList.valueOf(0xff21654d));parent.addView(b);b.setOnClickListener(click);return b;}
 TextView label(String s){TextView t=new TextView(this);t.setText(s);box.addView(t);return t;}
 public void onCreate(Bundle b){super.onCreate(b);setTitle("局域网互传");ScrollView scroll=new ScrollView(this);box=new LinearLayout(this);box.setOrientation(1);box.setPadding(30,24,30,24);scroll.addView(box);setContentView(scroll);
 LinearLayout root=box;home=new LinearLayout(this);home.setOrientation(1);root.addView(home);box=home;
 root.setBackgroundColor(0xfff2f7f4);label("局域网互传").setTextSize(28);button(box,"连接与设置",v->showSettings(true));
 status=label("尚未连接。打开连接设置，输入电脑上的地址和配对码。");status.setBackgroundColor(0xffd9ede2);status.setPadding(16,12,16,12);
 refresh=button(box,"刷新设备",v->poll());
 peers=new Spinner(this);box.addView(peers);send=button(box,"选择文件并发送",v->{int i=peers.getSelectedItemPosition();if(i<0||i>=ids.size())return;target=ids.get(i);Intent pick=new Intent(Intent.ACTION_OPEN_DOCUMENT).setType("*/*").addCategory(Intent.CATEGORY_OPENABLE);startActivityForResult(pick,1);});send.setEnabled(false);
 note=label("");inbox=new LinearLayout(this);inbox.setOrientation(1);box.addView(inbox);label("保持应用在前台。仅在可信局域网使用；明文传输，手机间经电脑中转。中断后请重新发送。");box=root;makeSettings();showSettings(true);
 }
 LinearLayout home,settings; TextView updateState; Button check,install; ProgressBar progress; boolean settingsOpen; JSONObject available;
 void showSettings(boolean open){settingsOpen=open;home.setVisibility(open?View.GONE:View.VISIBLE);settings.setVisibility(open?View.VISIBLE:View.GONE);
  View v=open?settings:home;float scale=android.provider.Settings.Global.getFloat(getContentResolver(),android.provider.Settings.Global.ANIMATOR_DURATION_SCALE,1);
  v.animate().cancel();v.setAlpha(1);if(scale>0){v.setAlpha(.65f);v.animate().alpha(1).setDuration(180).start();}}
 public void onBackPressed(){if(settingsOpen)showSettings(false);else super.onBackPressed();}
 void save(){getPreferences(0).edit().putString("url",address.getText().toString().trim()).putString("device",name.getText().toString().trim()).apply();}
 int installed()throws Exception{return getPackageManager().getPackageInfo(getPackageName(),0).versionCode;}
 void makeSettings(){settings=new LinearLayout(this);settings.setOrientation(1);box.addView(settings);box=settings;label("连接设置").setTextSize(26);
 label("电脑连接地址");address=field("电脑窗口显示的地址",getPreferences(0).getString("url",""));label("本机名称");name=field("设备名称",getPreferences(0).getString("device",Build.MODEL));
 label("配对码");pin=field("仅本次使用","");pin.setSaveEnabled(false);pin.setInputType(129);
 connect=button(box,"保存并连接",v->{save();pair();});button(box,"保存并返回",v->{save();showSettings(false);});
 try{label("应用更新 · 当前 "+getPackageManager().getPackageInfo(getPackageName(),0).versionName);}catch(Exception ignored){}
 updateState=label("源码版暂未配置更新渠道。");progress=new ProgressBar(this,null,android.R.attr.progressBarStyleHorizontal);progress.setMax(100);box.addView(progress);progress.setVisibility(View.GONE);
 check=button(box,"检查更新",v->checkUpdate());install=button(box,"下载并安装",v->downloadUpdate());install.setVisibility(View.GONE);
 }
 void checkUpdate(){Session s=session;available=null;install.setVisibility(View.GONE);if(s==null){updateState.setText("请先连接电脑");return;}
 check.setEnabled(false);updateState.setText("正在通过电脑查询 GitHub…");run(()->{try{
 JSONObject meta=new JSONObject(s.api("/update/check",null));boolean newer=meta.getInt("versionCode")>installed();
 runOnUiThread(()->{if(session!=s)return;available=newer?meta:null;updateState.setText(newer?"可更新至构建 "+meta.optInt("versionCode"):(meta.optInt("versionCode")==0?"暂未配置可用发布":"已是最新版本"));install.setVisibility(newer?View.VISIBLE:View.GONE);});
 }catch(Exception e){runOnUiThread(()->updateState.setText(e.getMessage()));}finally{runOnUiThread(()->check.setEnabled(true));}});}
 static String hex(byte[] bytes){StringBuilder x=new StringBuilder();for(byte b:bytes)x.append(String.format(java.util.Locale.ROOT,"%02x",b&255));return x.toString();}
 void validate(File f,int wanted)throws Exception{
 android.content.pm.PackageManager pm=getPackageManager();int flags=android.content.pm.PackageManager.GET_SIGNATURES;
 android.content.pm.PackageInfo a=pm.getPackageArchiveInfo(f.getPath(),flags),b=pm.getPackageInfo(getPackageName(),flags);
 if(a==null||!"local.landrop".equals(a.packageName)||a.versionCode!=wanted||a.versionCode<=b.versionCode||a.signatures==null||b.signatures==null||a.signatures.length!=1||b.signatures.length!=1||!a.signatures[0].equals(b.signatures[0]))throw new IOException("安装包身份、版本或签名校验失败");
 if(Build.VERSION.SDK_INT>=28){
 a=pm.getPackageArchiveInfo(f.getPath(),android.content.pm.PackageManager.GET_SIGNING_CERTIFICATES);b=pm.getPackageInfo(getPackageName(),android.content.pm.PackageManager.GET_SIGNING_CERTIFICATES);
 if(a==null||a.signingInfo==null||b.signingInfo==null||!Arrays.equals(a.signingInfo.getApkContentsSigners(),b.signingInfo.getApkContentsSigners()))throw new IOException("签名证书不匹配");}}
 void downloadUpdate(){Session s=session;JSONObject meta=available;if(s==null||meta==null)return;
 check.setEnabled(false);install.setEnabled(false);progress.setVisibility(View.VISIBLE);progress.setProgress(0);updateState.setText("正在下载并验证安装包…");
 run(()->{File tmp=File.createTempFile("update-",".part",getCacheDir());try{long size=meta.getLong("size");if(size<1||size>24*1024*1024)throw new IOException("安装包大小无效");
 HttpURLConnection c=s.open("/update/apk",false);try{if(c.getResponseCode()!=200)throw new IOException(updateError(c));java.security.MessageDigest hash=java.security.MessageDigest.getInstance("SHA-256");
 try(InputStream in=c.getInputStream();OutputStream out=new FileOutputStream(tmp)){byte[] buf=new byte[65536];long total=0;int n,last=-1;while((n=in.read(buf))!=-1){total+=n;if(total>size)throw new IOException("大小校验失败");out.write(buf,0,n);hash.update(buf,0,n);final int pct=(int)(100*total/size);if(pct!=last){last=pct;runOnUiThread(()->progress.setProgress(pct));}}
 if(total!=size||!hex(hash.digest()).equals(meta.getString("sha256")))throw new IOException("安装包哈希不匹配");}
 }finally{c.disconnect();}
 validate(tmp,meta.getInt("versionCode"));File verified=new File(getCacheDir(),"verified.apk");android.system.Os.rename(tmp.getPath(),verified.getPath());
 runOnUiThread(()->{try{if(session!=s)return;if(Build.VERSION.SDK_INT>=26&&!getPackageManager().canRequestPackageInstalls()){
 updateState.setText("请在系统设置中允许本应用安装更新，返回后再点下载并安装。");startActivity(new Intent(android.provider.Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,Uri.parse("package:"+getPackageName())));return;}
 Intent intent=new Intent(Intent.ACTION_VIEW).setDataAndType(UpdateFile.URI,"application/vnd.android.package-archive").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);startActivity(intent);updateState.setText("校验通过，请在系统安装界面确认。");}catch(Exception ex){updateState.setText("无法打开系统安装界面");}});
 }catch(Exception ex){runOnUiThread(()->updateState.setText(ex.getMessage()));}finally{tmp.delete();runOnUiThread(()->{check.setEnabled(true);install.setEnabled(true);progress.setVisibility(View.GONE);});}});}
 static String updateError(HttpURLConnection c)throws IOException{int code=c.getResponseCode();if(code==401)return "配对已失效，请重新连接电脑";if(code==429)return "请求较频繁，请稍后再试";
 String err="";if(c.getErrorStream()!=null)try(BufferedReader r=new BufferedReader(new InputStreamReader(c.getErrorStream(),"UTF-8"))){err=String.valueOf(r.readLine());}
 if(err.contains("login_required"))return "电脑上的 GitHub CLI 尚未登录";if(err.contains("cli_missing"))return "电脑尚未安装 GitHub CLI";if(err.contains("network_error"))return "电脑无法连接 GitHub，请检查网络";if(err.contains("not_found")||err.contains("github_denied"))return "更新渠道暂不可用";return "更新不可用，请检查电脑服务或发布包（"+code+"）";}

 void pair(){try{String val=address.getText().toString().trim();if(!val.contains("://"))val="http://"+val;URL u=new URL(val);String h=u.getHost();
 if(!u.getProtocol().equals("http")||u.getPort()<1||u.getPort()>65535||!h.matches("(10\\.|192\\.168\\.|172\\.(1[6-9]|2[0-9]|3[01])\\.).*")||!h.matches("[0-9]+(\\.[0-9]+){3}")||u.getUserInfo()!=null)throw new IOException("请输入电脑显示的私有 IPv4 地址和端口");
 for(String part:h.split("\\."))if(part.length()>3||Integer.parseInt(part)>255||!part.equals(""+Integer.parseInt(part)))throw new IOException("无效 IPv4");
 Session next=new Session("http://"+h+":"+u.getPort());JSONObject data=new JSONObject().put("code",pin.getText().toString().trim()).put("name",name.getText().toString());
 connect.setEnabled(false);status.setText("正在配对…");session=null;pending.clear();ids.clear();send.setEnabled(false);inbox.removeAllViews();last="";
 run(()->{try{next.api("/pair",data);runOnUiThread(()->{session=next;available=null;install.setVisibility(View.GONE);pin.setText("");showSettings(false);getPreferences(0).edit().putString("url",next.url).apply();poll();});}catch(Exception e){runOnUiThread(()->status.setText("连接失败。请核对电脑窗口中的地址和配对码，再点重新配对。"));throw e;}finally{runOnUiThread(()->connect.setEnabled(true));}});
 }catch(Exception e){message(e.getMessage());}}
 Runnable tick=new Runnable(){public void run(){if(visible){poll();clock.postDelayed(this,1400);}}};
 protected void onResume(){super.onResume();visible=true;clock.post(tick);}protected void onPause(){visible=false;clock.removeCallbacks(tick);super.onPause();}
 void poll(){Session s=session;if(s==null||polling)return;polling=true;run(()->{try{JSONObject state=new JSONObject(s.api("/state",null));runOnUiThread(()->{try{if(session==s)render(s,state);}catch(Exception e){message(e.getMessage());}});}catch(Exception e){runOnUiThread(()->{if(session==s){send.setEnabled(false);status.setText("连接中断。请检查 Wi-Fi，点刷新；电脑重启后需重新配对。");}});}finally{runOnUiThread(()->polling=false);}});}
 void render(Session s,JSONObject state)throws Exception{JSONArray devices=state.getJSONArray("peers"), jobs=state.getJSONArray("jobs");ArrayList<String> keys=new ArrayList<>(),names=new ArrayList<>();
 for(int i=0;i<devices.length();i++){JSONObject d=devices.getJSONObject(i);keys.add(d.getString("id"));names.add(d.getString("name")+" · "+keys.get(i).substring(0,4));}
 if(!keys.equals(ids)){String old=peers.getSelectedItemPosition()>=0&&peers.getSelectedItemPosition()<ids.size()?ids.get(peers.getSelectedItemPosition()):"";ids=keys;peers.setAdapter(new ArrayAdapter<String>(this,android.R.layout.simple_spinner_dropdown_item,names));if(keys.contains(old))peers.setSelection(keys.indexOf(old));}
 send.setEnabled(!ids.isEmpty());status.setText(ids.isEmpty()?"已连接，尚无其他在线设备。请确认电脑打开 LanDrop.exe，或在另一设备配对，再点刷新。":"已连接 · "+ids.size()+" 台在线设备");
 boolean changed=!last.equals(jobs.toString());if(changed){last=jobs.toString();inbox.removeAllViews();}
 for(int i=0;i<jobs.length();i++){JSONObject j=jobs.getJSONObject(i);String id=j.getString("id"),st=j.getString("status");boolean incoming=j.getBoolean("incoming");
 if(!incoming&&st.equals("ready")){Uri uri=pending.remove(id);if(uri!=null)run(()->upload(s,j,uri));}
 if(st.equals("rejected")||st.equals("failed"))pending.remove(id);
 if(changed){TextView row=new TextView(this);row.setText((incoming?"来自 "+j.getString("sender"):"发出")+" · "+j.getString("name")+" · "+j.getLong("size")+" 字节 · "+translate(st));inbox.addView(row);
 if(incoming&&st.equals("pending")){button(inbox,"同意并选择保存位置",v->{picking=j;Intent dest=new Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("application/octet-stream").putExtra(Intent.EXTRA_TITLE,j.optString("name"));startActivityForResult(dest,2);});button(inbox,"拒绝",v->run(()->s.api("/reject/"+id,new JSONObject())));}}}}
 String translate(String s){String[] a={"pending","ready","sending","done","failed","rejected"},b={"等待接收","已同意","传输中","已传输","传输中断","已拒绝"};int i=Arrays.asList(a).indexOf(s);return i<0?s:b[i];}
 protected void onActivityResult(int req,int code,Intent data){super.onActivityResult(req,code,data);if(code!=RESULT_OK||data==null||data.getData()==null||session==null)return;Session s=session;Uri uri=data.getData();
 if(req==1){String to=target;run(()->{String n;long size;try(Cursor c=getContentResolver().query(uri,new String[]{OpenableColumns.DISPLAY_NAME,OpenableColumns.SIZE},null,null,null)){if(c==null||!c.moveToFirst()||c.isNull(1))throw new IOException("无法获取文件大小，请先保存到手机");n=c.getString(0);size=c.getLong(1);}
 String id=(String)new JSONTokener(s.api("/offer",new JSONObject().put("to",to).put("name",n).put("size",size))).nextValue();runOnUiThread(()->{if(session==s)pending.put(id,uri);});message("已请求发送 "+n);});}
 if(req==2&&picking!=null){JSONObject j=picking;picking=null;run(()->receive(s,j,uri));}}
 static long copy(InputStream in,OutputStream out)throws IOException{byte[] buf=new byte[65536];long sum=0;int count;while((count=in.read(buf))!=-1){out.write(buf,0,count);sum+=count;}return sum;}
 void upload(Session s,JSONObject j,Uri uri)throws Exception{HttpURLConnection c=s.open("/upload/"+j.getString("id"),true);try{c.setFixedLengthStreamingMode(j.getLong("size"));try(InputStream in=getContentResolver().openInputStream(uri);OutputStream out=c.getOutputStream()){copy(in,out);}if(c.getResponseCode()!=200)throw new IOException("上传失败");message("已发送 "+j.getString("name"));}finally{c.disconnect();}}
 void receive(Session s,JSONObject j,Uri uri)throws Exception{HttpURLConnection c=s.open("/accept/"+j.getString("id"),true);try{c.setFixedLengthStreamingMode(0);c.getOutputStream().close();if(c.getResponseCode()!=200)throw new IOException("接收请求已过期");
 try(InputStream in=c.getInputStream();OutputStream out=getContentResolver().openOutputStream(uri,"wt")){if(copy(in,out)!=j.getLong("size"))throw new IOException("接收不完整");}message("已保存 "+j.getString("name"));}catch(Exception e){message("保存中断，请检查所选位置的文件");throw e;}finally{c.disconnect();}}
}