package br.com.controlesimples.lg;

import android.app.*;
import android.os.*;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.view.*;
import android.widget.*;
import org.json.*;
import java.util.concurrent.TimeUnit;
import okhttp3.*;

public class MainActivity extends Activity {
    private final OkHttpClient http = new OkHttpClient.Builder().readTimeout(0, TimeUnit.MILLISECONDS).build();
    private WebSocket socket;
    private EditText ipInput;
    private TextView status;
    private boolean paired = false;
    private String clientKey = "";
    private final Handler handler = new Handler(Looper.getMainLooper());
    private int seq = 1;
    private boolean muted = false;

    @Override public void onCreate(Bundle b) {
        super.onCreate(b);
        getWindow().setStatusBarColor(Color.rgb(16,17,26));
        getWindow().setNavigationBarColor(Color.rgb(16,17,26));
        clientKey = getPreferences(0).getString("client_key", "");
        showConnect();
    }
    private GradientDrawable bg(int color, int radius) {
        GradientDrawable d = new GradientDrawable(); d.setColor(color); d.setCornerRadius(radius); return d;
    }
    private TextView text(String s, int size, int color, boolean bold) {
        TextView t = new TextView(this); t.setText(s); t.setTextSize(size); t.setTextColor(color);
        t.setGravity(Gravity.CENTER); if (bold) t.setTypeface(null, Typeface.BOLD); return t;
    }
    private LinearLayout column() { LinearLayout l = new LinearLayout(this); l.setOrientation(1); l.setGravity(Gravity.CENTER_HORIZONTAL); return l; }
    private LinearLayout row() { LinearLayout l = new LinearLayout(this); l.setOrientation(0); l.setGravity(Gravity.CENTER); return l; }
    private void pad(View v, int a) { v.setPadding(a,a,a,a); }
    private TextView button(String label, int width, int height, Runnable action, boolean accent) {
        TextView b = text(label, 17, Color.WHITE, true); b.setBackground(bg(accent ? Color.rgb(112,83,242) : Color.rgb(43,45,61), 24));
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(width, height); p.setMargins(6,6,6,6); b.setLayoutParams(p);
        b.setOnClickListener(v -> { if (action != null) action.run(); }); return b;
    }
    private void showConnect() {
        LinearLayout root = column(); root.setBackgroundColor(Color.rgb(16,17,26)); pad(root, 24);
        root.addView(text("CONTROLE REMOTO", 25, Color.WHITE, true), new LinearLayout.LayoutParams(-1, 70));
        root.addView(text("LG Smart TV • Wi-Fi", 15, Color.rgb(172,174,194), false));
        root.addView(new Space(this), new LinearLayout.LayoutParams(1, 42));
        root.addView(text("Conectar à sua TV", 21, Color.WHITE, true));
        root.addView(text("Celular e TV precisam estar na mesma rede Wi-Fi.", 14, Color.rgb(172,174,194), false));
        ipInput = new EditText(this); ipInput.setSingleLine(true); ipInput.setHint("IP da TV (ex.: 192.168.1.50)"); ipInput.setHintTextColor(0xff9294a8); ipInput.setTextColor(Color.WHITE); ipInput.setTextSize(16); ipInput.setPadding(18,8,18,8); ipInput.setBackground(bg(0xff292b3b,18));
        LinearLayout.LayoutParams ep = new LinearLayout.LayoutParams(-1,58); ep.setMargins(0,28,0,14); root.addView(ipInput,ep);
        ipInput.setText(getPreferences(0).getString("tv_ip", ""));
        root.addView(button("CONECTAR", -1, 58, this::connect, true));
        status = text("Ao conectar, confirme o pedido de pareamento na tela da TV.", 13, 0xffb7b8ca, false);
        LinearLayout.LayoutParams st = new LinearLayout.LayoutParams(-1,-2); st.setMargins(0,24,0,0); root.addView(status,st);
        setContentView(root);
    }
    private void connect() {
        String ip = ipInput.getText().toString().trim();
        if (ip.isEmpty() || ip.contains(" ")) { status.setText("Informe o endereço IP da TV."); return; }
        getPreferences(0).edit().putString("tv_ip",ip).apply();
        if (socket != null) socket.close(1000,"reconnect");
        paired = false; status.setText("Conectando à TV...");
        Request req = new Request.Builder().url("ws://" + ip + ":3000").build();
        socket = http.newWebSocket(req, new WebSocketListener() {
            @Override public void onOpen(WebSocket ws, Response response) { register(ws); }
            @Override public void onMessage(WebSocket ws, String msg) {
                try {
                    JSONObject obj = new JSONObject(msg); JSONObject payload = obj.optJSONObject("payload");
                    if (payload != null && payload.has("client-key")) {
                        clientKey = payload.getString("client-key"); getPreferences(0).edit().putString("client_key",clientKey).apply(); paired = true;
                        handler.post(() -> { status.setText("TV pareada com sucesso!"); showRemote(); });
                    }
                    if ("registered".equals(obj.optString("type")) || (payload != null && payload.optBoolean("pairingComplete"))) {
                        paired = true; handler.post(() -> showRemote());
                    }
                    if ("error".equals(obj.optString("type"))) handler.post(() -> status.setText("A TV recusou a conexão. Tente parear novamente."));
                } catch (Exception ignored) {}
            }
            @Override public void onFailure(WebSocket ws, Throwable t, Response r) { handler.post(() -> { if(status!=null) status.setText("Não foi possível conectar. Confira o IP e a rede Wi-Fi."); }); }
            @Override public void onClosed(WebSocket ws, int code, String reason) { paired = false; }
        });
    }
    private void register(WebSocket ws) {
        try {
            JSONObject payload = new JSONObject(); payload.put("forcePairing", false); payload.put("pairingType", "PROMPT");
            if (!clientKey.isEmpty()) payload.put("client-key", clientKey);
            JSONObject signed = new JSONObject(); signed.put("created", "20261220"); signed.put("appId", "com.lge.test"); signed.put("vendorId", "com.lge");
            JSONObject manifest = new JSONObject(); manifest.put("manifestVersion", 1); manifest.put("appVersion", "1.0"); manifest.put("signed", signed);
            JSONArray perms = new JSONArray(); perms.put("CONTROL_AUDIO"); perms.put("CONTROL_INPUT_TEXT"); perms.put("CONTROL_MOUSE_AND_KEYBOARD"); perms.put("READ_RUNNING_APPS"); perms.put("READ_INSTALLED_APPS"); perms.put("LAUNCH"); perms.put("CONTROL_POWER"); perms.put("READ_CURRENT_CHANNEL"); perms.put("READ_TV_CHANNEL_LIST"); manifest.put("permissions",perms);
            payload.put("manifest",manifest);
            JSONObject msg = new JSONObject(); msg.put("type","register"); msg.put("id","register_0"); msg.put("payload",payload); ws.send(msg.toString());
            handler.post(() -> { if(status!=null) status.setText("Pedido enviado. Autorize a conexão na TV LG."); });
        } catch(Exception e) { handler.post(() -> status.setText("Erro ao iniciar pareamento.")); }
    }
    private void send(String uri) { send(uri, new JSONObject()); }
    private void send(String uri, JSONObject payload) {
        if (socket == null || !paired) { Toast.makeText(this,"Conecte e pareie a TV primeiro.",Toast.LENGTH_SHORT).show(); return; }
        try { JSONObject m = new JSONObject(); m.put("type","request"); m.put("id","cmd_"+(seq++)); m.put("uri","ssap://"+uri); m.put("payload",payload); socket.send(m.toString()); }
        catch(Exception ignored) {}
    }
    private void showRemote() {
        LinearLayout root = column(); root.setBackgroundColor(0xff10111a); pad(root,16);
        LinearLayout top = row(); top.addView(text("CONTROLE REMOTO",19,Color.WHITE,true),new LinearLayout.LayoutParams(0,56,1));
        top.addView(button("TV",64,44,() -> showConnect(),false)); root.addView(top);
        root.addView(text("●  CONECTADO À TV LG",12,0xff7fe0ad,true));
        LinearLayout power = row(); power.addView(button("⏻",68,58,() -> send("system/turnOff"),false));
        power.addView(button("MUTE",90,58,() -> { muted = !muted; try { JSONObject p = new JSONObject(); p.put("mute", muted); send("audio/setMute", p); } catch(Exception ignored) {} },false));
        power.addView(button("HOME",90,58,() -> send("system.launcher/open"),false)); root.addView(power);
        root.addView(new Space(this),new LinearLayout.LayoutParams(1,16));
        LinearLayout nav = column(); nav.addView(button("▲",76,58,() -> send("com.webos.service.networkinput/sendUp"),false));
        LinearLayout middle = row(); middle.addView(button("◀",76,58,() -> send("com.webos.service.networkinput/sendLeft"),false));
        middle.addView(button("OK",76,58,() -> send("com.webos.service.networkinput/sendEnter"),true));
        middle.addView(button("▶",76,58,() -> send("com.webos.service.networkinput/sendRight"),false)); nav.addView(middle);
        nav.addView(button("▼",76,58,() -> send("com.webos.service.networkinput/sendDown"),false)); root.addView(nav);
        LinearLayout back = row(); back.addView(button("VOLTAR",112,52,() -> send("com.webos.service.networkinput/sendBack"),false));
        back.addView(button("VOLUME +",112,52,() -> send("audio/volumeUp"),false)); root.addView(back);
        LinearLayout controls = row(); controls.addView(button("CANAL +",112,52,() -> send("tv/channelUp"),false));
        controls.addView(button("VOLUME −",112,52,() -> send("audio/volumeDown"),false)); root.addView(controls);
        root.addView(button("CANAL −",112,52,() -> send("tv/channelDown"),false));
        root.addView(text("A TV pode pedir autorização novamente após redefinir o pareamento.",11,0xff85879c,false));
        setContentView(root);
    }
    @Override protected void onDestroy() { if(socket!=null) socket.close(1000,"app closed"); super.onDestroy(); }
}