// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.jbp201.slateport;

import android.app.Activity;
import android.app.AlertDialog;
import android.net.*;
import android.widget.TextView;
import java.net.*;
import java.io.IOException;
import javax.net.ssl.*;

final class ConnectivityTest {
    private static String check(Network n,String host) {
        HttpsURLConnection h=null;
        try {
            if(n.getAllByName(host).length==0) return "DNS 无地址";
            h=(HttpsURLConnection)n.openConnection(new URL("https://"+host+"/"));
            h.setConnectTimeout(6000); h.setReadTimeout(6000);
            h.setRequestMethod("HEAD"); h.setInstanceFollowRedirects(false);
            h.setUseCaches(false);
            int code=h.getResponseCode();
            return code<100?"未返回有效状态":"HTTPS "+code;
        } catch(UnknownHostException e) {return "DNS 解析失败";}
        catch(SocketTimeoutException e) {return "连接超时";}
        catch(SSLException e) {return "TLS 校验失败";}
        catch(IOException|RuntimeException e) {return "连接不可用";}
        finally { if(h!=null) h.disconnect(); }
    }
    static void open(Activity a) {
        new AlertDialog.Builder(a).setTitle("刷新与检测网络")
            .setMessage("重新同步安卓当前网络信息并检测 www.apple.com、apps.apple.com 和 github.com。只发送公开网页请求，不读取账号、不修改 DNS。结果反映安卓连接，无法证明商店登录可用。")
            .setPositiveButton("开始",(d,i)->run(a)).setNegativeButton("取消",null).show();
    }
    private static void run(Activity a) {
        AlertDialog modal=new AlertDialog.Builder(a).setTitle("安卓网络诊断").setMessage("正在刷新网络信息…")
            .setPositiveButton("关闭",null).show();
        android.content.Context context=a.getApplicationContext();
        new Thread(()->{
            ConnectivityManager cm=context.getSystemService(ConnectivityManager.class);
            NetworkLink.refreshHost(context, Device.MAC.home(context));
            Network n=cm.getActiveNetwork();
            StringBuilder body=new StringBuilder();
            if(n==null) body.append("安卓未连接网络。");
            else {
                NetworkCapabilities caps=cm.getNetworkCapabilities(n);
                body.append(caps!=null&&caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
                    ?"安卓网络已验证":"安卓尚未确认可联网");
                for(String host:new String[]{"www.apple.com","apps.apple.com","github.com"}) {
                    if(Thread.currentThread().isInterrupted())return;
                    body.append("\n").append(host).append("  ·  ").append(check(n,host));
                    String partial=body.toString();
                    a.runOnUiThread(()->{if(!a.isDestroyed()&&modal.isShowing())modal.setMessage(partial+"\n\n正在检查…");});
                }
                if(!n.equals(cm.getActiveNetwork())) body.append("\n网络已切换，请重新检测。");
                body.append("\n\n返回 HTTP 状态说明已建立连接。若只有某个应用失败，请分别核对该服务的支持情况。"
                    +"\n\n切换网络后如仍异常，请先保存文档，关掉 macOS 再启动，以便刷新来宾网络。");
            }
            a.runOnUiThread(()->{if(!a.isDestroyed()&&modal.isShowing())modal.setMessage(body.toString());});
        },"SlatePort-connectivity").start();
    }
}
