package net.oxog.phonebox.legacy;

import android.graphics.Color;
import android.net.Uri;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import org.json.JSONException;
import org.json.JSONObject;

/** A local custom HTML document. No Java object is exposed to the old WebView. */
final class LegacyHtmlWidget extends WebView {
    interface Actions { void run(String id); void runValue(String id, double value); void go(String page); }
    private final Actions actions;
    private JSONObject latest;
    private String sent = "";
    private boolean loaded;

    private static final String PRELUDE = "<!doctype html><meta charset='utf-8'><meta name='viewport' content='width=device-width,initial-scale=1'>" +
        "<style>html,body{margin:0;background:transparent;color:#eef2f6;font-family:sans-serif}</style>" +
        "<script>(function(){var data={},subs={},last={},timers={},values={};" +
        "function send(op,id,v){var u='phonebox://'+op+'/?id='+encodeURIComponent(String(id));if(v!==undefined)u+='&value='+encodeURIComponent(String(v));window.location.href=u;}" +
        "window.phonebox={data:data,on:function(k,f){if(typeof f!=='function')return;(subs[k]=subs[k]||[]).push(f);if(data[k]!==undefined)try{f(data[k]);}catch(e){}}," +
        "run:function(id,v){if(v===undefined||v===null){send('run',id);return;}v=Number(v);if(!isFinite(v))return;id=String(id);values[id]=v;" +
        "var now=(new Date()).getTime(),wait=300-(now-(last[id]||0));if(wait<=0){last[id]=now;send('run',id,v);}else if(!timers[id])timers[id]=setTimeout(function(){timers[id]=0;last[id]=(new Date()).getTime();send('run',id,values[id]);},wait);}," +
        "goto:function(id){send('goto',id);}};window.__phoneboxUpdate=function(json){var next;try{next=JSON.parse(json);}catch(e){return;}" +
        "for(var k in next)if(next.hasOwnProperty(k)){data[k]=next[k];var a=subs[k]||[];for(var i=0;i<a.length;i++)try{a[i](next[k]);}catch(e){}}};})();</script>";

    LegacyHtmlWidget(MainActivity activity, JSONObject options, Actions callback) {
        super(activity); actions = callback;
        WebSettings settings = getSettings();
        settings.setJavaScriptEnabled(true); settings.setJavaScriptCanOpenWindowsAutomatically(false);
        settings.setSupportMultipleWindows(false); settings.setAllowFileAccess(false); settings.setBlockNetworkLoads(true);
        settings.setDomStorageEnabled(false); settings.setSaveFormData(false); settings.setSavePassword(false);
        setBackgroundColor(Color.TRANSPARENT);
        setWebViewClient(new WebViewClient() {
            @Override public boolean shouldOverrideUrlLoading(WebView view, String url) {
                try {
                    Uri uri = Uri.parse(url); String id = uri.getQueryParameter("id");
                    if (!"phonebox".equals(uri.getScheme()) || id == null || id.length() == 0 || id.length() > 256) return true;
                    if ("goto".equals(uri.getHost())) actions.go(id);
                    else if ("run".equals(uri.getHost())) {
                        String value = uri.getQueryParameter("value");
                        if (value == null) actions.run(id);
                        else { double number = Double.parseDouble(value); if (!Double.isNaN(number) && !Double.isInfinite(number)) actions.runValue(id, number); }
                    }
                } catch (RuntimeException ignored) { }
                return true;
            }
            @Override public void onPageFinished(WebView view, String url) { loaded = true; sendLatest(); }
        });
        String html = options.optString("html", "");
        if (html.length() == 0) html = "<p>Configure o HTML no editor do PhoneBox.</p>";
        loadDataWithBaseURL(null, PRELUDE + html, "text/html", "UTF-8", null);
    }

    void refresh(JSONObject payload) { latest = payload; sendLatest(); }
    private void sendLatest() {
        if (!loaded || latest == null) return;
        try {
            JSONObject data = new JSONObject(), state = new JSONObject();
            for (String key : new String[] {"pc", "media", "ping"}) state.put(key, latest.opt(key));
            data.put("state", state);
            for (String key : new String[] {"weather", "work", "quotas"}) data.put(key, latest.opt(key));
            data.put("push", latest.optJSONObject("htmlPush") == null ? new JSONObject() : latest.optJSONObject("htmlPush"));
            String json = data.toString(); if (json.equals(sent)) return; sent = json;
            String quoted = JSONObject.quote(json).replace("\u2028", "\\u2028").replace("\u2029", "\\u2029");
            loadUrl("javascript:window.__phoneboxUpdate(" + quoted + ")");
        } catch (JSONException ignored) { }
    }
}
