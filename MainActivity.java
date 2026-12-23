package com.lightning.alley;
import android.app.Activity;
import android.os.Bundle;
import android.webkit.*;
import java.net.*;
import java.io.*;
import java.util.*;
import org.json.*;

public class MainActivity extends Activity {
 WebView web; ServerSocket server; volatile String remote="127.0.0.1";
 final Map<String,JSONObject> peers=new HashMap<>();
 final int port=18765;
 public class Bridge {
  @JavascriptInterface public String host(){remote="127.0.0.1"; try {
   for(NetworkInterface n:Collections.list(NetworkInterface.getNetworkInterfaces())) {
    if(!n.isUp() || n.isLoopback()) continue;
    String name=n.getName().toLowerCase(Locale.US);
    if(!(name.startsWith("wlan")||name.startsWith("ap")||name.startsWith("swlan")||name.startsWith("softap")||name.startsWith("rndis"))) continue;
    for(InetAddress a:Collections.list(n.getInetAddresses())) if(a instanceof Inet4Address && a.isSiteLocalAddress()) {
     StringBuilder s=new StringBuilder(); for(byte b:a.getAddress()) s.append(String.format(Locale.US,"%02X",b&255)); return s.toString();
    }
   }
  }catch(Exception ignored){} return "";}
  @JavascriptInterface public boolean join(String code){try {if(code==null)return false; String c=code.trim().toUpperCase(Locale.US); if(!c.matches("[0-9A-F]{12}"))return false; StringBuilder ip=new StringBuilder();for(int i=0;i<8;i+=2){if(i>0)ip.append('.');ip.append(Integer.parseInt(c.substring(i,i+2),16));} remote=ip.toString();return true;}catch(Exception e){return false;}}
 }
 @Override public void onCreate(Bundle b){super.onCreate(b); try{server=new ServerSocket(port,50,InetAddress.getByName("0.0.0.0")); new Thread(()->{while(!server.isClosed())try{Socket s=server.accept();new Thread(()->serve(s)).start();}catch(Exception e){break;}}).start();}catch(Exception e){finish();return;}
 web=new WebView(this);setContentView(web);web.getSettings().setJavaScriptEnabled(true);web.getSettings().setDomStorageEnabled(true);web.getSettings().setAllowFileAccess(false);web.getSettings().setMediaPlaybackRequiresUserGesture(false);web.addJavascriptInterface(new Bridge(),"LanBridge");web.setWebViewClient(new WebViewClient(){@Override public boolean shouldOverrideUrlLoading(WebView v,WebResourceRequest r){return !r.getUrl().toString().startsWith("http://127.0.0.1:"+port+"/");}});web.loadUrl("http://127.0.0.1:"+port+"/");}
 void serve(Socket s){try(Socket sock=s){sock.setSoTimeout(5000);InputStream in=sock.getInputStream();ByteArrayOutputStream h=new ByteArrayOutputStream();int c;while((c=in.read())!=-1){h.write(c);byte[] b=h.toByteArray();int l=b.length;if(l>=4&&b[l-4]==13&&b[l-3]==10&&b[l-2]==13&&b[l-1]==10)break;if(l>16384)return;}String header=h.toString("ISO-8859-1");String[] first=header.split("\r\n")[0].split(" ");int len=0;for(String line:header.split("\r\n"))if(line.toLowerCase(Locale.US).startsWith("content-length:"))len=Integer.parseInt(line.substring(15).trim());if(len<0||len>1000000)return;byte[] body=new byte[len];new DataInputStream(in).readFully(body);byte[] out;String type;
 if(first[0].equals("GET")&&(first[1].equals("/")||first[1].equals("/index.html"))){try(InputStream a=getAssets().open("index.html")){ByteArrayOutputStream buf=new ByteArrayOutputStream();byte[] tmp=new byte[8192];int n;while((n=a.read(tmp))!=-1)buf.write(tmp,0,n);out=buf.toByteArray();}type="text/html; charset=utf-8";}
 else if(first[0].equals("POST")&&first[1].equals("/api")){try{String target=remote;if(!target.equals("127.0.0.1") && sock.getInetAddress().isLoopbackAddress()){HttpURLConnection con=(HttpURLConnection)new URL("http://"+target+":"+port+"/api").openConnection();con.setConnectTimeout(3000);con.setReadTimeout(3000);con.setRequestMethod("POST");con.setDoOutput(true);con.setRequestProperty("Content-Type","application/json");try(OutputStream o=con.getOutputStream()){o.write(body);}ByteArrayOutputStream buf=new ByteArrayOutputStream();try(InputStream a=con.getInputStream()){byte[] tmp=new byte[4096];int n;while((n=a.read(tmp))!=-1)buf.write(tmp,0,n);}out=buf.toByteArray();con.disconnect();}else out=api(new JSONObject(new String(body,"UTF-8"))).toString().getBytes("UTF-8");}catch(Exception e){out="{\"error\":\"Connection failed\"}".getBytes("UTF-8");}type="application/json";}
 else {out=new byte[0];type="text/plain";}
 OutputStream o=sock.getOutputStream();o.write(("HTTP/1.1 200 OK\r\nContent-Type: "+type+"\r\nContent-Length: "+out.length+"\r\nCache-Control: no-store\r\nConnection: close\r\n\r\n").getBytes("UTF-8"));o.write(out);o.flush();}catch(Exception ignored){}}
 synchronized JSONObject api(JSONObject d)throws Exception {long now=System.currentTimeMillis();Iterator<String> it=peers.keySet().iterator();while(it.hasNext()){JSONObject p=peers.get(it.next());if(now-p.getLong("time")>30000)it.remove();}String op=d.optString("op"),id=d.optString("id");if(op.equals("register")){String name=d.optString("name","");if(name.isEmpty())name=UUID.randomUUID().toString();if(peers.containsKey(name))return new JSONObject().put("error","ID already in use");String token=UUID.randomUUID().toString();peers.put(name,new JSONObject().put("token",token).put("time",now).put("q",new JSONArray()));return new JSONObject().put("id",name).put("token",token);}JSONObject p=peers.get(id);if(p==null||!p.optString("token").equals(d.optString("token")))return new JSONObject().put("error","Disconnected");p.put("time",now);if(op.equals("poll")){JSONArray q=p.getJSONArray("q");p.put("q",new JSONArray());return new JSONObject().put("events",q);}if(op.equals("destroy")){peers.remove(id);return new JSONObject().put("ok",true);}if(op.equals("send")){JSONObject t=peers.get(d.optString("to"));if(t==null)return new JSONObject().put("error","Peer not found");JSONArray q=t.getJSONArray("q");if(q.length()<300)q.put(new JSONObject().put("from",id).put("data",d.opt("data")));return new JSONObject().put("ok",true);}return new JSONObject().put("error","Invalid request");}
 @Override public void onDestroy(){try{server.close();}catch(Exception ignored){}super.onDestroy();}
}
