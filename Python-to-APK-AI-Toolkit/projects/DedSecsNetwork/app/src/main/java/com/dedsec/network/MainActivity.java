package com.dedsec.network;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.content.res.ColorStateList;
import android.content.res.Configuration;
import android.graphics.Color;
import android.graphics.Typeface;
import android.os.Build;
import android.os.Bundle;
import android.view.View;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.IDN;
import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.NetworkInterface;
import java.net.Socket;
import java.net.URI;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.security.cert.Certificate;
import java.security.cert.X509Certificate;
import java.text.DateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Enumeration;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import javax.net.ssl.HttpsURLConnection;

public final class MainActivity extends Activity {
    private static final int REQUEST_SAVE_REPORT = 3051;
    private static final int BLACK=0xFF000000, PANEL=0xFF170F21, PURPLE=0xFF8B5CF6;
    private static final int MUTED=0xFFBAAED0;
    private final ExecutorService worker=Executors.newSingleThreadExecutor();
    private Future<?> active;
    private Spinner tool;
    private EditText target, ports;
    private TextView output;
    private ScrollView pageScroller, reportScroll;
    private Button start, cancel;
    private volatile boolean stopped=false;
    private final AtomicInteger generation = new AtomicInteger();
    private String reportToSave;

    @Override protected void attachBaseContext(Context original) {
        String language=original.getSharedPreferences("ui",MODE_PRIVATE).getString("language","");
        if(!language.equals("en") && !language.equals("el")) {
            super.attachBaseContext(original); return;
        }
        Configuration c=new Configuration(original.getResources().getConfiguration());
        c.setLocale(new Locale(language));
        super.attachBaseContext(original.createConfigurationContext(c));
    }

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        getWindow().setStatusBarColor(BLACK);
        getWindow().setNavigationBarColor(BLACK);
        // Let the full diagnostic page scroll on compact Android screens.
        pageScroller=new ScrollView(this);
        pageScroller.setFillViewport(true);
        pageScroller.setBackgroundColor(BLACK);
        LinearLayout root=new LinearLayout(this);
        root.setFocusableInTouchMode(true);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(14),dp(8),dp(14),dp(8));
        pageScroller.addView(root);
        root.setBackgroundColor(BLACK);
        if(Build.VERSION.SDK_INT>=35) root.setOnApplyWindowInsetsListener((v,i)->{
            v.setPadding(dp(14),dp(8)+i.getSystemWindowInsetTop(),
                dp(14),dp(8)+i.getSystemWindowInsetBottom());
            return i;
        });
        TextView heading=label(getString(R.string.heading),23,Color.WHITE);
        heading.setTypeface(Typeface.DEFAULT_BOLD);
        root.addView(heading);
        root.addView(label(getString(R.string.subtitle),12,MUTED));
        Button language=button(getString(R.string.language));
        language.setOnClickListener(v->{
            String current=getResources().getConfiguration().getLocales().get(0).getLanguage();
            getSharedPreferences("ui",MODE_PRIVATE).edit()
                .putString("language",current.equals("el")?"en":"el").apply();
            recreate();
        });
        root.addView(language,new LinearLayout.LayoutParams(-1,dp(46)));

        tool=new Spinner(this);
        ArrayAdapter<String> options=new ArrayAdapter<>(this,
            android.R.layout.simple_spinner_dropdown_item,
            getResources().getStringArray(R.array.tools));
        tool.setAdapter(options);
        root.addView(tool,new LinearLayout.LayoutParams(-1,dp(50)));

        target=new EditText(this);
        target.setSingleLine(true);
        target.setTextColor(Color.WHITE);
        target.setHintTextColor(MUTED);
        target.setHint(R.string.target);
        root.addView(target,new LinearLayout.LayoutParams(-1,dp(55)));
        ports=new EditText(this);
        ports.setSingleLine(true);
        ports.setTextColor(Color.WHITE);
        ports.setHintTextColor(MUTED);
        ports.setHint(R.string.ports);
        ports.setText("22,80,443,8080,8443");
        root.addView(ports,new LinearLayout.LayoutParams(-1,dp(52)));
        ports.setVisibility(View.GONE);
        tool.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override public void onItemSelected(AdapterView<?> parent, View view, int pos, long id) {
                ports.setVisibility(pos == 3 ? View.VISIBLE : View.GONE);
            }
            @Override public void onNothingSelected(AdapterView<?> parent) {
                ports.setVisibility(View.GONE);
            }
        });

        LinearLayout actions=new LinearLayout(this);
        start=button(getString(R.string.run));
        start.setOnClickListener(v->startSelected());
        actions.addView(start,new LinearLayout.LayoutParams(0,dp(50),1));
        cancel=button(getString(R.string.cancel));
        cancel.setEnabled(false);
        cancel.setOnClickListener(v->{
            stopped=true;
            generation.incrementAndGet();
            if(active!=null) active.cancel(true);
            output.setText(R.string.cancelled);
            buttons(false);
        });
        LinearLayout.LayoutParams gap=new LinearLayout.LayoutParams(0,dp(50),1);
        gap.leftMargin=dp(8);
        actions.addView(cancel,gap);
        root.addView(actions);

        LinearLayout reportActions = new LinearLayout(this);
        Button copy=button(getString(R.string.copy));
        copy.setOnClickListener(v->{
            ClipboardManager clipboard=(ClipboardManager)getSystemService(CLIPBOARD_SERVICE);
            clipboard.setPrimaryClip(ClipData.newPlainText("DedSec Network",output.getText()));
            Toast.makeText(this,R.string.copied,Toast.LENGTH_SHORT).show();
        });
        reportActions.addView(copy,new LinearLayout.LayoutParams(0,dp(44),1));
        Button save=button(getString(R.string.save_report));
        save.setOnClickListener(v->saveReport());
        LinearLayout.LayoutParams saveParams = new LinearLayout.LayoutParams(0,dp(44),1);
        saveParams.leftMargin=dp(8);
        reportActions.addView(save,saveParams);
        root.addView(reportActions);
        root.addView(label(getString(R.string.privacy),11,MUTED));
        reportScroll=new ScrollView(this);
        reportScroll.setFillViewport(true);
        output=label(getString(R.string.ready),14,Color.WHITE);
        output.setTextIsSelectable(true);
        output.setBackgroundColor(PANEL);
        output.setPadding(dp(12),dp(14),dp(12),dp(14));
        reportScroll.addView(output);
        root.addView(reportScroll,new LinearLayout.LayoutParams(-1,dp(260)));
        root.addView(label(getString(R.string.tool_note),11,MUTED));
        getWindow().setSoftInputMode(
            android.view.WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN);
        setContentView(pageScroller);
        root.requestFocus();
        if (state != null) {
            reportToSave = state.getString("pendingReport");
            String previous = state.getString("lastOutput");
            if (previous != null) output.setText(previous);
        }
    }

    private int dp(int x) { return Math.round(x*getResources().getDisplayMetrics().density); }
    private TextView label(String t,int size,int color) {
        TextView v=new TextView(this);
        v.setText(t); v.setTextSize(size); v.setTextColor(color);
        v.setPadding(dp(3),dp(4),dp(3),dp(4));
        return v;
    }
    private Button button(String value) {
        Button b=new Button(this);
        b.setText(value); b.setAllCaps(false);
        b.setTextColor(Color.WHITE);
        b.setBackgroundTintList(ColorStateList.valueOf(PURPLE));
        return b;
    }
    private String tr(String en,String el) {
        String lang=getResources().getConfiguration().getLocales().get(0).getLanguage();
        return lang.equals("el")?el:en;
    }
    private void buttons(boolean working) {
        start.setEnabled(!working);
        cancel.setEnabled(working);
    }
    private void startSelected() {
        int index=tool.getSelectedItemPosition();
        String input=target.getText().toString().trim();
        String specifiedPorts=ports.getText().toString().trim();
        if(index!=0 && index!=7 && index!=13 && input.isEmpty()) {
            output.setText(R.string.empty); return;
        }
        if(index==3) {
            new AlertDialog.Builder(this).setTitle(R.string.authorized_title)
                .setMessage(R.string.authorized)
                .setPositiveButton(R.string.continue_action,(d,w)->perform(index,input,specifiedPorts))
                .setNegativeButton(android.R.string.cancel,null).show();
        } else if(index==13) {
            new AlertDialog.Builder(this).setTitle(R.string.speed_title)
                .setMessage(R.string.speed_warning)
                .setPositiveButton(R.string.continue_action,(d,w)->perform(index,input,specifiedPorts))
                .setNegativeButton(android.R.string.cancel,null).show();
        } else perform(index,input,specifiedPorts);
    }
    private void perform(int operation,String value,String portList) {
        if(active!=null) active.cancel(true);
        stopped=false;
        final int id = generation.incrementAndGet();
        buttons(true);
        output.setText(R.string.running);
        active=worker.submit(()->{
            String result;
            try {
                switch(operation) {
                    case 0: result=interfaces(); break;
                    case 1: result=dns(value); break;
                    case 2: result=headers(value); break;
                    case 3: result=probePorts(value,portList); break;
                    case 4: result=subnet(value); break;
                    case 5: result=tls(value); break;
                    case 6: result=reverse(value); break;
                    case 7: result=externalIp(); break;
                    case 8: result=rdap(value); break;
                    case 9: result=webHints(value); break;
                    case 10: result=NetworkExtraTools.securityHeaders(value, isGreek()); break;
                    case 11: result=NetworkExtraTools.robots(value, isGreek()); break;
                    case 12: result=NetworkExtraTools.links(value, isGreek()); break;
                    case 13: result=NetworkExtraTools.smallDownloadSample(isGreek()); break;
                    default: result="Invalid operation";
                }
            } catch(Exception error) {
                String detail=error.getMessage()==null?error.toString():error.getMessage();
                result=getString(R.string.failure,detail);
            }
            final String text=stopped?getString(R.string.cancelled):result;
            runOnUiThread(()->{
                if (generation.get() != id || isFinishing() || isDestroyed()) return;
                output.setText(text);
                buttons(false);
                // Bring completed diagnostics into view after the worker exits.
                if(pageScroller!=null && reportScroll!=null)
                    pageScroller.post(()->pageScroller.smoothScrollTo(0,
                        Math.max(0,reportScroll.getTop()-dp(50))));
            });
        });
    }
    private boolean isGreek() {
        return getResources().getConfiguration().getLocales().get(0).getLanguage().equals("el");
    }

    private void saveReport() {
        String text = output.getText().toString();
        if (text.trim().isEmpty() || text.equals(getString(R.string.ready))
                || text.equals(getString(R.string.running))) {
            Toast.makeText(this, R.string.no_report, Toast.LENGTH_LONG).show();
            return;
        }
        reportToSave = text;
        Intent document = new Intent(Intent.ACTION_CREATE_DOCUMENT);
        document.addCategory(Intent.CATEGORY_OPENABLE);
        document.setType("text/plain");
        String when = new SimpleDateFormat("yyyyMMdd-HHmm", Locale.ROOT).format(new Date());
        document.putExtra(Intent.EXTRA_TITLE, "DedSecNetwork-" + when + ".txt");
        startActivityForResult(document, REQUEST_SAVE_REPORT);
    }

    @Override protected void onSaveInstanceState(Bundle out) {
        if (reportToSave != null && reportToSave.length() <= 30000) {
            out.putString("pendingReport", reportToSave);
        }
        out.putString("lastOutput", output.getText().toString().substring(0,
            Math.min(30000, output.getText().length())));
        super.onSaveInstanceState(out);
    }

    @Override protected void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request, result, data);
        if (request != REQUEST_SAVE_REPORT) return;
        if (result != RESULT_OK || data == null || data.getData() == null || reportToSave == null)
            return;
        final Uri uri = data.getData();
        final String report = reportToSave;
        reportToSave = null;
        new Thread(() -> {
            try (OutputStream stream = getContentResolver().openOutputStream(uri)) {
                if (stream == null) throw new IllegalStateException("Document is not writable");
                stream.write(report.getBytes(StandardCharsets.UTF_8));
                runOnUiThread(() -> Toast.makeText(this, R.string.report_saved,
                    Toast.LENGTH_SHORT).show());
            } catch (Exception ex) {
                runOnUiThread(() -> Toast.makeText(this,
                    getString(R.string.failure, ex.getMessage()), Toast.LENGTH_LONG).show());
            }
        }, "network-report-export").start();
    }

    private String interfaces() throws Exception {
        StringBuilder out=new StringBuilder(tr("Local interfaces","Τοπικές διεπαφές")).append("\n\n");
        Enumeration<NetworkInterface> list=NetworkInterface.getNetworkInterfaces();
        if(list==null) return tr("No interfaces visible","Δεν υπάρχουν ορατές διεπαφές");
        for(NetworkInterface iface:Collections.list(list)) {
            if(stopped) break;
            out.append(iface.getName()).append(" (").append(iface.getDisplayName()).append(")\n");
            for(InetAddress address:Collections.list(iface.getInetAddresses()))
                out.append("  ").append(address.getHostAddress()).append("\n");
        }
        return out.toString();
    }
    private String host(String input) throws Exception {
        String trimmed=input.trim();
        if(trimmed.isEmpty() || trimmed.length()>253) throw new IllegalArgumentException("Host is empty or too long");
        URI uri=new URI(trimmed.contains("://")?trimmed:"https://"+trimmed);
        String result=uri.getHost();
        if(result==null || result.trim().isEmpty()) throw new IllegalArgumentException("Invalid hostname / URL");
        if(result.contains(":")) return result; // IPv6 literal
        return IDN.toASCII(result,IDN.USE_STD3_ASCII_RULES);
    }
    private String dns(String value) throws Exception {
        String hostname=host(value);
        StringBuilder out=new StringBuilder("DNS: ").append(hostname).append("\n");
        for(InetAddress addr:InetAddress.getAllByName(hostname)) {
            if(stopped) break;
            out.append(addr instanceof Inet4Address?"A ":"AAAA ")
                .append(addr.getHostAddress()).append("\n");
        }
        return out.toString();
    }
    private URL httpsUrl(String value) throws Exception {
        String raw=value.trim();
        URL uri=new URL(raw.contains("://")?raw:"https://"+raw);
        if(!"https".equalsIgnoreCase(uri.getProtocol()))
            throw new IllegalArgumentException("HTTPS is required");
        if(uri.getUserInfo()!=null) throw new IllegalArgumentException("Credentials in URL not supported");
        return uri;
    }
    private HttpURLConnection connection(URL url,String method) throws Exception {
        HttpURLConnection conn=(HttpURLConnection)url.openConnection();
        conn.setConnectTimeout(6500);
        conn.setReadTimeout(6500);
        conn.setInstanceFollowRedirects(false);
        conn.setRequestMethod(method);
        conn.setRequestProperty("User-Agent","DedSecNetworkAndroid/1.0");
        return conn;
    }
    private String headers(String value) throws Exception {
        HttpURLConnection conn=connection(httpsUrl(value),"HEAD");
        try {
            int code=conn.getResponseCode();
            StringBuilder out=new StringBuilder("HTTP ").append(code).append(" ")
                .append(conn.getResponseMessage()).append("\n\n");
            for(Map.Entry<String,List<String>> h:conn.getHeaderFields().entrySet()) {
                out.append(h.getKey()==null?"Status":h.getKey()).append(": ");
                out.append(h.getValue()==null?"":String.join(", ",h.getValue())).append("\n");
            }
            return out.toString();
        } finally { conn.disconnect(); }
    }
    private String probePorts(String value,String list) throws Exception {
        String hostname=host(value);
        if(!list.matches("[0-9,\\s]+")) throw new IllegalArgumentException("Use comma-separated TCP ports");
        Set<Integer> selected=new LinkedHashSet<>();
        for(String item:list.split(",")) {
            String trimmed=item.trim();
            if(trimmed.isEmpty()) continue;
            int port=Integer.parseInt(trimmed);
            if(port<1 || port>65535) throw new IllegalArgumentException("Ports must be 1–65535");
            selected.add(port);
        }
        if(selected.isEmpty() || selected.size()>32) throw new IllegalArgumentException("Choose 1–32 TCP ports");
        InetAddress addr=InetAddress.getByName(hostname);
        StringBuilder out=new StringBuilder(tr("TCP reachability on ","Προσβασιμότητα TCP: "))
            .append(hostname).append(" (").append(addr.getHostAddress()).append(")\n\n");
        for(int port:selected) {
            if(stopped || Thread.currentThread().isInterrupted()) break;
            try(Socket socket=new Socket()) {
                socket.connect(new InetSocketAddress(addr,port),650);
                out.append(port).append(": ").append(tr("open","ανοιχτή")).append("\n");
            } catch(Exception e) {
                out.append(port).append(": ").append(tr("closed / filtered","κλειστή / φιλτραρισμένη")).append("\n");
            }
        }
        return out.toString();
    }
    private long ipv4(String s) throws Exception {
        if(!s.matches("[0-9]{1,3}(\\.[0-9]{1,3}){3}"))
            throw new IllegalArgumentException("IPv4 address required");
        String[] items=s.split("\\.");
        long number=0;
        for(String item:items) {
            int n=Integer.parseInt(item);
            if(n>255) throw new IllegalArgumentException("IPv4 octet out of range");
            number=(number<<8)|n;
        }
        return number;
    }
    private String dotted(long ip) {
        return ((ip>>>24)&255)+"."+((ip>>>16)&255)+"."+((ip>>>8)&255)+"."+(ip&255);
    }
    private String subnet(String cidr) throws Exception {
        String[] pieces=cidr.split("/");
        if(pieces.length!=2) throw new IllegalArgumentException("Use IPv4/prefix, e.g. 192.168.1.0/24");
        long ip=ipv4(pieces[0].trim());
        int prefix=Integer.parseInt(pieces[1].trim());
        if(prefix<0 || prefix>32) throw new IllegalArgumentException("Prefix must be /0 to /32");
        long mask=prefix==0?0:(0xffffffffL<<(32-prefix))&0xffffffffL;
        long network=ip&mask;
        long broadcast=network|(~mask&0xffffffffL);
        long total=1L<<(32-prefix);
        long hosts=prefix<=30?total-2:total;
        return "IP: "+dotted(ip)+"\n"
            +tr("Netmask: ","Μάσκα: ")+dotted(mask)+"\n"
            +tr("Network: ","Δίκτυο: ")+dotted(network)+"\n"
            +tr("Broadcast: ","Εκπομπή: ")+dotted(broadcast)+"\n"
            +tr("Total addresses: ","Σύνολο διευθύνσεων: ")+total+"\n"
            +tr("Usable (conventional): ","Χρήσιμες (συμβατικά): ")+hosts;
    }
    private String tls(String value) throws Exception {
        String hostname=host(value);
        HttpsURLConnection conn=(HttpsURLConnection)new URL("https://"+hostname+"/").openConnection();
        conn.setConnectTimeout(6500);
        conn.setReadTimeout(6500);
        try {
            conn.connect(); // Default Android certificate and hostname validation remain enabled.
            StringBuilder out=new StringBuilder("TLS: ").append(hostname).append("\n\n");
            for(Certificate certificate:conn.getServerCertificates()) {
                if(certificate instanceof X509Certificate) {
                    X509Certificate x=(X509Certificate)certificate;
                    out.append(tr("Subject: ","Θέμα: ")).append(x.getSubjectX500Principal()).append("\n")
                        .append(tr("Issuer: ","Εκδότης: ")).append(x.getIssuerX500Principal()).append("\n")
                        .append(tr("Valid from: ","Ισχύει από: ")).append(DateFormat.getDateTimeInstance().format(x.getNotBefore())).append("\n")
                        .append(tr("Expires: ","Λήγει: ")).append(DateFormat.getDateTimeInstance().format(x.getNotAfter())).append("\n\n");
                }
            }
            return out.toString();
        } finally { conn.disconnect(); }
    }
    private String reverse(String value) throws Exception {
        String hostname=host(value);
        InetAddress ip=InetAddress.getByName(hostname);
        return "IP: "+ip.getHostAddress()+"\nPTR: "+ip.getCanonicalHostName();
    }
    private String read(HttpURLConnection conn,int limit) throws Exception {
        try(InputStream input=conn.getInputStream(); ByteArrayOutputStream bytes=new ByteArrayOutputStream()) {
            byte[] buffer=new byte[8192];
            int size;
            while((size=input.read(buffer))!=-1) {
                if(stopped || Thread.currentThread().isInterrupted()) break;
                if(bytes.size()+size>limit) {
                    bytes.write(buffer,0,Math.max(0,limit-bytes.size()));
                    break;
                }
                bytes.write(buffer,0,size);
            }
            return bytes.toString("UTF-8");
        } finally { conn.disconnect(); }
    }
    private String externalIp() throws Exception {
        HttpURLConnection conn=connection(new URL("https://api.ipify.org?format=json"),"GET");
        JSONObject data=new JSONObject(read(conn,4096));
        return tr("Public IPv4: ","Δημόσια IPv4: ")+data.optString("ip","?");
    }
    private String rdap(String value) throws Exception {
        String domain=host(value);
        if(domain.contains(":") || !domain.matches("[A-Za-z0-9.-]{1,253}"))
            throw new IllegalArgumentException(tr("Valid domain required", "Χρειάζεται έγκυρο domain"));
        // rdap.org bootstraps registrations by redirecting to registry-specific
        // RDAP endpoints. We follow at most four HTTPS redirects explicitly:
        // the shared connection() helper intentionally disables redirects.
        URL endpoint=new URL("https://rdap.org/domain/"+domain);
        String response=null;
        for(int redirect=0; redirect<=4; redirect++) {
            if(stopped || Thread.currentThread().isInterrupted())
                throw new InterruptedException(tr("Cancelled", "Ακυρώθηκε"));
            HttpURLConnection conn=connection(endpoint,"GET");
            try {
                conn.setRequestProperty("Accept", "application/rdap+json, application/json");
                int status=conn.getResponseCode();
                if(status>=300 && status<400) {
                    if(redirect>=4)
                        throw new IOException("Too many RDAP redirects");
                    String location=conn.getHeaderField("Location");
                    if(location==null || location.trim().isEmpty())
                        throw new IOException("RDAP redirect missing Location");
                    URL next=new URL(endpoint,location);
                    if(!"https".equalsIgnoreCase(next.getProtocol())
                        || next.getHost()==null || next.getHost().isEmpty()
                        || next.getUserInfo()!=null)
                        throw new IOException("Unsafe RDAP redirect rejected");
                    endpoint=next;
                    continue;
                }
                if(status!=200) throw new IOException("RDAP HTTP "+status);
                response=read(conn,256*1024);
                if(response.trim().isEmpty())
                    throw new IOException("RDAP returned an empty response");
                break;
            } finally {
                conn.disconnect();
            }
        }
        if(response==null) throw new IOException("RDAP response unavailable");
        JSONObject data=new JSONObject(response);
        StringBuilder out=new StringBuilder("RDAP: ").append(domain).append("\n\n");
        out.append("Handle: ").append(data.optString("handle","—")).append("\n");
        out.append("LDH: ").append(data.optString("ldhName","—")).append("\n");
        if(data.has("status")) out.append("Status: ").append(data.optJSONArray("status")).append("\n");
        if(data.has("events")) out.append("Events: ").append(data.optJSONArray("events")).append("\n");
        return out.toString();
    }
    private String webHints(String value) throws Exception {
        URL url=httpsUrl(value);
        HttpURLConnection conn=connection(url,"GET");
        String html=read(conn,256*1024);
        String lower=html.toLowerCase(Locale.ROOT);
        Matcher title=Pattern.compile("<title[^>]*>(.*?)</title>",Pattern.CASE_INSENSITIVE|Pattern.DOTALL).matcher(html);
        String pageTitle=title.find()?title.group(1).replaceAll("\\s+"," ").trim():"—";
        StringBuilder out=new StringBuilder("URL: ").append(url).append("\n")
            .append(tr("Title: ","Τίτλος: ")).append(pageTitle).append("\n");
        List<String> hints=new ArrayList<>();
        if(lower.contains("wp-content") || lower.contains("wordpress")) hints.add("WordPress");
        if(lower.contains("joomla")) hints.add("Joomla");
        if(lower.contains("drupal")) hints.add("Drupal");
        if(lower.contains("shopify")) hints.add("Shopify");
        out.append(tr("CMS hints (not proof): ","Ενδείξεις CMS (όχι απόδειξη): "))
            .append(hints.isEmpty()?"—":String.join(", ",hints));
        return out.toString();
    }
    @Override protected void onDestroy() {
        generation.incrementAndGet();
        stopped=true;
        if(active!=null) active.cancel(true);
        worker.shutdownNow();
        super.onDestroy();
    }
}
