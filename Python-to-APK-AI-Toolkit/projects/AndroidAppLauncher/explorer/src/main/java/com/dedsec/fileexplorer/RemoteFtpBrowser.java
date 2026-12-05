package com.dedsec.fileexplorer;

import android.app.AlertDialog;
import android.content.Intent;
import android.net.Uri;
import android.widget.*;
import java.io.*;
import java.util.*;
import java.util.concurrent.*;
import javax.net.ssl.SSLContext;
import org.apache.commons.net.ftp.*;

final class RemoteFtpBrowser {
    static final int SAVE_FILE=74;
    private final ExplorerActivity activity;
    private final boolean greek;
    private final ExecutorService worker=Executors.newSingleThreadExecutor();
    private String host,user,password,selected;
    private int port;
    private boolean tls;
    private volatile boolean closed;
    RemoteFtpBrowser(ExplorerActivity activity,boolean greek){this.activity=activity;this.greek=greek;}
    private String t(String en,String el){return greek?el:en;}
    private EditText field(LinearLayout form,String hint){
        EditText e=new EditText(activity);e.setSingleLine(true);e.setHint(hint);form.addView(e);return e;
    }
    void show(){
        LinearLayout form=new LinearLayout(activity);form.setOrientation(1);
        EditText address=field(form,t("Server name or IP","Όνομα διακομιστή ή IP"));
        EditText number=field(form,t("Port","Θύρα"));number.setInputType(2);number.setText("21");
        EditText login=field(form,t("Username","Όνομα χρήστη"));
        EditText secret=field(form,t("Password","Κωδικός"));secret.setInputType(129);
        CheckBox secure=new CheckBox(activity);secure.setText("FTPS · TLS");secure.setChecked(true);form.addView(secure);
        new AlertDialog.Builder(activity).setTitle("FTP / FTPS").setView(form).setNegativeButton(android.R.string.cancel,null)
            .setPositiveButton(t("Connect","Σύνδεση"),(d,n)->{
                try{
                    host=address.getText().toString().trim();port=Integer.parseInt(number.getText().toString());
                    if(host.isEmpty()||port<1||port>65535)throw new IOException(t("Invalid server or port","Μη έγκυρος διακομιστής ή θύρα"));
                    user=login.length()==0?"anonymous":login.getText().toString();password=secret.getText().toString();
                    validate(user);validate(password);tls=secure.isChecked();
                    if(tls)browse("/");else new AlertDialog.Builder(activity).setMessage(t("Plain FTP sends your login and files without encryption.","Το απλό FTP στέλνει στοιχεία σύνδεσης και αρχεία χωρίς κρυπτογράφηση."))
                        .setNegativeButton(android.R.string.cancel,null).setPositiveButton(t("Connect","Σύνδεση"),(a,b)->browse("/")).show();
                }catch(Exception e){failure(e);}
            }).show();
    }
    private static void validate(String value)throws IOException{
        if(value.indexOf('\r')>=0||value.indexOf('\n')>=0||value.indexOf(0)>=0)throw new IOException("Invalid FTP name");
    }
    private interface Operation{void run(FTPClient client)throws Exception;}
    private void use(Operation operation){
        worker.execute(()->{
            FTPClient client=null;
            try{
                if(tls){
                    FTPSClient secure=new FTPSClient(false,SSLContext.getDefault());secure.setEndpointCheckingEnabled(true);client=secure;
                }else client=new FTPClient();
                client.setConnectTimeout(12000);client.setDefaultTimeout(15000);client.setDataTimeout(30000);
                client.setAutodetectUTF8(true);client.connect(host,port);client.setSoTimeout(20000);
                if(!FTPReply.isPositiveCompletion(client.getReplyCode())||!client.login(user,password))throw new IOException("FTP "+client.getReplyCode());
                if(tls){((FTPSClient)client).execPBSZ(0);((FTPSClient)client).execPROT("P");}
                client.enterLocalPassiveMode();
                if(!client.setFileType(FTP.BINARY_FILE_TYPE))throw new IOException("FTP "+client.getReplyCode());
                operation.run(client);
            }catch(Exception e){activity.runOnUiThread(()->failure(e));}
            finally{if(client!=null&&client.isConnected())try{client.disconnect();}catch(IOException ignored){}}
        });
    }
    private boolean alive(){return !closed&&!activity.isFinishing()&&!activity.isDestroyed();}
    private void failure(Exception e){if(alive())Toast.makeText(activity,String.valueOf(e.getLocalizedMessage()),Toast.LENGTH_LONG).show();}
    private void browse(String directory){
        use(client->{
            if(!client.changeWorkingDirectory(directory))throw new IOException("FTP "+client.getReplyCode());
            List<FTPFile> files=new ArrayList<>(Arrays.asList(client.listFiles()));
            if(!FTPReply.isPositiveCompletion(client.getReplyCode()))throw new IOException("FTP "+client.getReplyCode());
            files.removeIf(f->f==null||!(f.isDirectory()||f.isFile())||f.getName().equals(".")||f.getName().equals("..")||f.getName().contains("/")||f.getName().matches("(?s).*[\\r\\n\\x00].*"));
            files.sort(Comparator.comparing((FTPFile f)->!f.isDirectory()).thenComparing(FTPFile::getName,String.CASE_INSENSITIVE_ORDER));
            activity.runOnUiThread(()->{
                if(!alive())return;
                String[] labels=new String[files.size()];
                for(int i=0;i<files.size();i++)labels[i]=(files.get(i).isDirectory()?"▸  ":"")+files.get(i).getName();
                AlertDialog.Builder dialog=new AlertDialog.Builder(activity).setTitle(host+"  "+directory)
                    .setItems(labels,(d,i)->{
                        FTPFile item=files.get(i);String path=directory+(directory.endsWith("/")?"":"/")+item.getName();
                        if(item.isDirectory())browse(path);else{
                            selected=path;activity.startActivityForResult(new Intent(Intent.ACTION_CREATE_DOCUMENT)
                                .setType("application/octet-stream").putExtra(Intent.EXTRA_TITLE,item.getName()),SAVE_FILE);
                        }
                    }).setNegativeButton(android.R.string.cancel,null);
                if(!directory.equals("/"))dialog.setNeutralButton(t("Up","Πάνω"),(d,n)->browse(new File(directory).getParent()));
                dialog.show();
            });
        });
    }
    void save(Uri to){
        String path=selected;selected=null;if(path==null)return;
        use(client->{try(OutputStream out=activity.getContentResolver().openOutputStream(to,"wt")){
            if(out==null||!client.retrieveFile(path,out))throw new IOException("FTP "+client.getReplyCode());
        }
        activity.runOnUiThread(()->{if(alive())Toast.makeText(activity,t("File saved","Το αρχείο αποθηκεύτηκε"),Toast.LENGTH_SHORT).show();});});
    }
    void close(){closed=true;worker.shutdownNow();}
}
