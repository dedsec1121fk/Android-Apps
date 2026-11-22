package com.dedsec.qafixture.iconpack;
import android.app.Activity;
import android.os.Bundle;
import android.widget.TextView;
import android.view.Gravity;
public final class MainActivity extends Activity{
 @Override public void onCreate(Bundle b){
  super.onCreate(b);
  TextView note=new TextView(this);
  note.setText("DedSec icon-pack compatibility fixture");
  note.setGravity(Gravity.CENTER);
  setContentView(note);
 }
}
