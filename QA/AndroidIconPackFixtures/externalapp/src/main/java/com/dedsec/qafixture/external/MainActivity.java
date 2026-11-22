package com.dedsec.qafixture.external;
import android.app.Activity;
import android.os.Bundle;
import android.widget.TextView;
import android.view.Gravity;
public final class MainActivity extends Activity{
 @Override public void onCreate(Bundle b){
  super.onCreate(b);
  TextView status=new TextView(this);
  status.setText("External app launched successfully");
  status.setTextSize(22);
  status.setGravity(Gravity.CENTER);
  setContentView(status);
 }
}
